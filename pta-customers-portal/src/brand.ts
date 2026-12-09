import { existsSync, readFileSync, statSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import path from 'node:path';
import type { Request, Response } from 'express';
import { asset, BRAND_TYPES, type Business, log, type TenantRegistry } from '@pta/portal-kit';
import type { BrandSettings } from './config.ts';

/** The built-in brand files (the brand folder next to src/ and dist/). */
const BUILT_IN = fileURLToPath(new URL('../brand/', import.meta.url));
const FILE_NAME = /^[a-z0-9][a-z0-9_-]*\.(svg|png|jpg|webp|ico|css|json)$/;
const BANNER_TYPES = ['jpg', 'webp', 'png', 'svg'];
/**
 * Stable names for pages elsewhere (the sign-in pages), whatever the business's files are: {@code /brand/logo} (SVG
 * first, else PNG) and {@code /brand/banner} (its first header picture).
 */
const ALIASES: Record<string, string[]> = {
  logo: ['logo.svg', 'logo.png'],
  banner: ['banner-1', 'banner'].flatMap((n) => BANNER_TYPES.map((ext) => `${n}.${ext}`)),
};

/**
 * The brand's files at /brand/{file}: the business's own when it has the file (pta-tenant's, for a site serving the
 * business of its host; else the configured assets folder), else the built-in default. Only plain file names of known
 * kinds are served. And the brand itself, for the SPA.
 */
export class Brand {
  constructor(
    private readonly settings: BrandSettings,
    private readonly registry: TenantRegistry,
    private readonly builtIn = BUILT_IN,
  ) {}

  /** /brand/:file */
  async serve(req: Request, res: Response): Promise<void> {
    const name = String(req.params.file);
    const business = req.pta?.business;
    const fixed = business === undefined;
    try {
      if (ALIASES[name]) {
        const candidates = ALIASES[name];
        if (fixed) {
          const found = candidates.find((n) => this.own(n) || this.builtInFile(n));
          this.send(res, found ?? candidates[0], found ? this.read(found) : undefined, 3600);
        } else {
          const found = candidates.find((n) => asset(business, n));
          this.send(res, found ?? candidates[0], found ? (await this.registry.asset(business.tenant.id, found)).data : undefined, 300);
        }
        return;
      }
      if (!FILE_NAME.test(name)) {
        res.status(404).end();
        return;
      }
      if (fixed) {
        this.send(res, name, this.read(name), 3600);
      } else {
        const content = asset(business, name) ? (await this.registry.asset(business.tenant.id, name)).data : this.readBuiltIn(name);
        this.send(res, name, content, 300);
      }
    } catch (failure) {
      log.warn(`brand file ${name} not served: ${String(failure)}`);
      if (!res.headersSent) res.status(502).end();
    }
  }

  /** The brand of the site's business, for the SPA: pta-tenant's for the business of the host, else the configured one. */
  document(business: Business | undefined): Record<string, unknown> {
    if (business) {
      const tenant = business.tenant;
      const brand = tenant.brand ?? {};
      const contact = brand.contact ?? {};
      const banners = this.banners(business, brand.bannerPositions ?? []);
      return {
        name: tenant.name,
        tagline: brand.tagline,
        subline: brand.subline,
        currency: tenant.currency,
        defaultLanguage: brand.defaultLanguage,
        languages: brand.languages,
        contact: { place: contact.place, address: contact.address, email: contact.email, phone: contact.phone },
        links: Object.entries(brand.links ?? {}).map(([label, url]) => ({ label, url })),
        logo: this.first(business, ['logo.svg', 'logo.png']),
        banner: banners[0]?.url,
        favicon: this.first(business, ['favicon.svg', 'favicon.png', 'favicon.ico']),
        messages: this.first(business, ['messages.json']),
        banners,
        bannerSeconds: brand.bannerSeconds == null ? 6 : Math.max(3, brand.bannerSeconds),
        offerings: tenant.offerings,
      };
    }
    const s = this.settings;
    const banners = this.banners(undefined, s.bannerPositions);
    return {
      name: s.name,
      tagline: s.tagline,
      subline: s.subline,
      currency: s.currency.toUpperCase(),
      defaultLanguage: s.defaultLanguage,
      languages: s.languages,
      contact: { ...s.contact },
      links: Object.keys(s.links).sort().map((label) => ({ label, url: s.links[label] })),
      logo: this.first(undefined, ['logo.svg', 'logo.png']),
      banner: banners[0]?.url,
      favicon: this.first(undefined, ['favicon.svg', 'favicon.png', 'favicon.ico']),
      messages: this.first(undefined, ['messages.json']),
      banners,
      bannerSeconds: Math.max(3, s.bannerSeconds),
    };
  }

  /** The numbered banners (banner-1, banner-2...), else the single one, each with its position if given. */
  private banners(business: Business | undefined, positions: string[]) {
    const urls: string[] = [];
    for (let i = 1; i <= 9; i++) {
      const found = this.first(business, BANNER_TYPES.map((ext) => `banner-${i}.${ext}`));
      if (found) urls.push(found);
    }
    if (urls.length === 0) {
      const single = this.first(business, BANNER_TYPES.map((ext) => `banner.${ext}`));
      if (single) urls.push(single);
    }
    return urls.map((url, i) => {
      const size = this.dimensions(business, url);
      return { url, position: i < positions.length ? positions[i].trim() : undefined, width: size?.[0], height: size?.[1] };
    });
  }

  /** The URL of the first of the files the site has (its own or a default), if any. */
  private first(business: Business | undefined, candidates: string[]): string | undefined {
    const found = candidates.find((name) => (business ? asset(business, name) !== undefined : this.own(name) !== undefined)
      || this.builtInFile(name) !== undefined);
    return found ? `/brand/${found}` : undefined;
  }

  /** The picture's width and height in pixels, from the registry or its header; undefined when unknown (an SVG). */
  private dimensions(business: Business | undefined, url: string): [number, number] | undefined {
    const name = url.substring(url.lastIndexOf('/') + 1);
    const own = business ? asset(business, name) : undefined;
    if (own) return own.width == null || own.height == null ? undefined : [own.width, own.height];
    const bytes = this.read(name);
    return bytes ? imageSize(bytes) : undefined;
  }

  private send(res: Response, name: string, content: Buffer | undefined, maxAge: number): void {
    if (!content) {
      res.status(404).end();
      return;
    }
    res.set({
      'Content-Type': BRAND_TYPES[name.substring(name.lastIndexOf('.') + 1)],
      'Cache-Control': `public, max-age=${maxAge}`,
      'X-Content-Type-Options': 'nosniff',
    }).send(content);
  }

  /** The configured site's file (its assets folder), else the default. */
  private read(name: string): Buffer | undefined {
    const own = this.own(name);
    return own ? readFileSync(own) : this.readBuiltIn(name);
  }

  private readBuiltIn(name: string): Buffer | undefined {
    const file = this.builtInFile(name);
    return file ? readFileSync(file) : undefined;
  }

  private own(name: string): string | undefined {
    return this.settings.assetsDir ? regularFile(path.join(this.settings.assetsDir, name)) : undefined;
  }

  private builtInFile(name: string): string | undefined {
    return regularFile(path.join(this.builtIn, name));
  }
}

function regularFile(file: string): string | undefined {
  try {
    return existsSync(file) && statSync(file).isFile() ? file : undefined;
  } catch {
    return undefined;
  }
}

/** A PNG's, JPEG's, GIF's or WebP's size, read from its header (the image is not decoded). */
export function imageSize(b: Buffer): [number, number] | undefined {
  if (b.length >= 24 && b.readUInt32BE(0) === 0x89504e47) return [b.readUInt32BE(16), b.readUInt32BE(20)];
  if (b.length >= 10 && b.toString('latin1', 0, 3) === 'GIF') return [b.readUInt16LE(6), b.readUInt16LE(8)];
  if (b.length >= 30 && b.toString('latin1', 0, 4) === 'RIFF' && b.toString('latin1', 8, 12) === 'WEBP') {
    const chunk = b.toString('latin1', 12, 16);
    if (chunk === 'VP8 ') return [b.readUInt16LE(26) & 0x3fff, b.readUInt16LE(28) & 0x3fff];
    if (chunk === 'VP8L') {
      const bits = b.readUInt32LE(21);
      return [(bits & 0x3fff) + 1, ((bits >> 14) & 0x3fff) + 1];
    }
    if (chunk === 'VP8X') return [b.readUIntLE(24, 3) + 1, b.readUIntLE(27, 3) + 1];
    return undefined;
  }
  if (b.length >= 4 && b[0] === 0xff && b[1] === 0xd8) {
    let at = 2;
    while (at + 9 < b.length) {
      if (b[at] !== 0xff) return undefined;
      const marker = b[at + 1];
      const length = b.readUInt16BE(at + 2);
      // start of frame (not DHT, JPG, DAC)
      if (marker >= 0xc0 && marker <= 0xcf && marker !== 0xc4 && marker !== 0xc8 && marker !== 0xcc) {
        return [b.readUInt16BE(at + 7), b.readUInt16BE(at + 5)];
      }
      at += 2 + length;
    }
  }
  return undefined;
}
