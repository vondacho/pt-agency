import express, { type Request, type Router } from 'express';
import { type Asset, isStatus, Problem, problem, relayDetail, seg, tenantOf } from '@pta/portal-kit';
import type { Json, Services } from './services.ts';

const TENANT_UNAVAILABLE = 'The registry of businesses is temporarily unavailable.';
/** The largest picture the owner sends (pta-tenant takes 10 MB). */
export const MAX_PICTURE = 10 * 1024 * 1024;
/** The header's pictures: banner-1 to banner-9, shown in that order (else a single banner). */
export const MAX_BANNERS = 9;
const BANNER = /^banner(-[1-9])?\.(jpg|png|webp|svg)$/;
const NUMBERED = /^banner-([1-9])\./;
const LOGOS = ['logo.svg', 'logo.png'];
/** The icon of its sites' browser tabs, in the order the portals take them. */
const FAVICONS = ['favicon.svg', 'favicon.png', 'favicon.ico'];
/** The texts of the business's site the owner words, per language: keys of its dictionaries (messages.json). */
export const SITE_TEXTS = ['home.title', 'home.intro', 'shop.lead', 'info.contactIntro'];
const LIMITS = { line: 200, text: 2000, links: 10, label: 40, url: 500 };
const EMAIL = /^[^@\s]+@[^@\s]+\.[^@\s]+$/;
/** The part of a picture kept in view, as CSS's object-position: two percentages. */
const POSITION = /^(100|[1-9]?[0-9])% (100|[1-9]?[0-9])%$/;

type Texts = Record<string, string>;

/** What the owner words of the brand; each part left out is kept as it is. */
export interface BrandInput {
  tagline?: Texts;
  subline?: Texts;
  contact?: { place?: string; address?: string; email?: string; phone?: string };
  links?: { label: string; url: string }[];
  bannerSeconds?: number | null;
  /** banner file → the part of it kept in view, e.g. {"banner-1.jpg": "50% 30%"} */
  positions?: Record<string, string>;
  /** language → site text key → its wording; empty: the site's own */
  texts?: Record<string, Texts>;
}

/** The type of a picture, from its first bytes: PNG, JPEG or WebP; undefined for anything else. */
export function pictureType(data: Buffer): 'png' | 'jpg' | 'webp' | undefined {
  if (data.length >= 8 && data.subarray(0, 8).equals(Buffer.from([0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a]))) return 'png';
  if (data.length >= 3 && data[0] === 0xff && data[1] === 0xd8 && data[2] === 0xff) return 'jpg';
  if (data.length >= 12 && data.toString('latin1', 0, 4) === 'RIFF' && data.toString('latin1', 8, 12) === 'WEBP') return 'webp';
  return undefined;
}

const TYPES: Record<string, string> = { png: 'image/png', jpg: 'image/jpeg', webp: 'image/webp', svg: 'image/svg+xml', ico: 'image/x-icon' };

/** The header's pictures in the order the portals show them: the numbered ones, else the single one. */
export function bannersOf(assets: Asset[]): Asset[] {
  const numbered = assets.filter((a) => BANNER.test(a.name) && NUMBERED.test(a.name))
    .sort((a, b) => Number(NUMBERED.exec(a.name)![1]) - Number(NUMBERED.exec(b.name)![1]));
  // one file per number: the portals take jpg, then webp, png, svg
  const order = ['jpg', 'webp', 'png', 'svg'];
  const shown = new Map<string, Asset>();
  for (const a of numbered.sort((x, y) => order.indexOf(ext(x.name)) - order.indexOf(ext(y.name)))) {
    const n = NUMBERED.exec(a.name)![1];
    if (!shown.has(n)) shown.set(n, a);
  }
  const list = [...shown.entries()].sort(([a], [b]) => Number(a) - Number(b)).map(([, a]) => a);
  if (list.length > 0) return list;
  const single = order.map((e) => assets.find((a) => a.name === `banner.${e}`)).find(Boolean);
  return single ? [single] : [];
}

function ext(name: string): string {
  return name.substring(name.lastIndexOf('.') + 1);
}

/** A text the owner sends: trimmed, at most {@code max} characters; 400 otherwise. */
function text(value: unknown, what: string, max: number): string {
  if (value == null) return '';
  if (typeof value !== 'string') throw problem(400, `${what} must be a text.`);
  const trimmed = value.trim();
  if (trimmed.length > max) throw problem(400, `${what} is ${max} characters at most.`);
  return trimmed;
}

/** Sets or, when empty, removes a nested key of a dictionary (home.title); empty parents go too. */
function setKey(dictionary: Json, key: string, value: string) {
  const [group, name] = key.split('.');
  const parent = dictionary[group] && typeof dictionary[group] === 'object' ? dictionary[group] : undefined;
  if (value) {
    dictionary[group] = { ...(parent ?? {}), [name]: value };
  } else if (parent) {
    delete parent[name];
    if (Object.keys(parent).length === 0) delete dictionary[group];
  }
}

function getKey(dictionary: Json | undefined, key: string): string {
  const [group, name] = key.split('.');
  const value = dictionary?.[group]?.[name];
  return typeof value === 'string' ? value : '';
}

/**
 * The business's brand, worded and pictured by its owner in the back office: the header's words, its contact and links,
 * the main texts of its site per language (in its messages.json), its logo and the header's pictures (PNG, JPEG or
 * WebP: an SVG or the colours, theme.css, stay the operator's, in the console). The business is the request's.
 */
export class BrandEditor {
  constructor(
    private readonly services: Services,
    /** called once the brand changed: the portal then forgets the business it keeps */
    private readonly changed: () => void,
  ) {}

  private get tenants() {
    return this.services.tenant;
  }

  /**
   * The change made anew on the business as it is now, when another one came since it was read (pta-tenant's 412): both
   * are then kept, e.g. the operator's who suspends it while its owner words its brand.
   */
  private async again<T>(change: () => Promise<T>): Promise<T> {
    for (let left = 2; ; left--) {
      try {
        return await change();
      } catch (failure) {
        if (left === 0 || !(failure instanceof Problem) || failure.status !== 412) throw failure;
      }
    }
  }

  private async tenant(id: string): Promise<Json> {
    return this.tenants.get<Json>(`/tenants/${seg(id)}`).catch((f) => { throw relayDetail(f, TENANT_UNAVAILABLE); });
  }

  private async assets(id: string): Promise<Asset[]> {
    return this.tenants.get<Asset[]>(`/tenants/${seg(id)}/assets`).catch((f) => { throw relayDetail(f, TENANT_UNAVAILABLE); });
  }

  /** Its messages.json, parsed; empty when it has none. 409 when it is not a JSON object (the operator's to mend). */
  private async messages(id: string, assets: Asset[]): Promise<Json> {
    if (!assets.some((a) => a.name === 'messages.json')) return {};
    const file = await this.tenants.bytes(`/tenants/${seg(id)}/assets/messages.json`)
      .catch((f) => { throw relayDetail(f, TENANT_UNAVAILABLE); });
    try {
      const parsed = JSON.parse(file.data.toString('utf8'));
      if (parsed && typeof parsed === 'object' && !Array.isArray(parsed)) return parsed;
    } catch {
      // below
    }
    throw problem(409, "The site's wording (messages.json) cannot be read: the platform's operator can mend it.");
  }

  /** The brand as the owner edits it. */
  async get(req: Request) {
    const id = tenantOf(req);
    const [tenant, assets] = await Promise.all([this.tenant(id), this.assets(id)]);
    const brand: Json = tenant.brand ?? {};
    const languages: string[] = brand.languages?.length ? brand.languages : [brand.defaultLanguage ?? 'en'];
    const messages = await this.messages(id, assets);
    const banners = bannersOf(assets);
    const positions: string[] = brand.bannerPositions ?? [];
    return {
      name: tenant.name,
      languages,
      defaultLanguage: brand.defaultLanguage ?? languages[0],
      tagline: brand.tagline ?? {},
      subline: brand.subline ?? {},
      contact: { place: '', address: '', email: '', phone: '', ...(brand.contact ?? {}) },
      links: Object.entries(brand.links ?? {}).map(([label, url]) => ({ label, url })),
      bannerSeconds: brand.bannerSeconds ?? null,
      texts: Object.fromEntries(languages.map((l) => [l, Object.fromEntries(SITE_TEXTS.map((k) => [k, getKey(messages[l], k)]))])),
      logo: LOGOS.map((n) => assets.find((a) => a.name === n)).find(Boolean) ?? null,
      favicon: FAVICONS.map((n) => assets.find((a) => a.name === n)).find(Boolean) ?? null,
      banners: banners.map((b, i) => ({ ...b, position: positions[i]?.trim() || null })),
      maxBanners: MAX_BANNERS,
    };
  }

  /** Saves what the owner worded; what the input leaves out stays. */
  async save(req: Request, input: BrandInput | undefined) {
    await this.again(() => this.change(req, input));
    this.changed();
    return this.get(req);
  }

  private async change(req: Request, input: BrandInput | undefined): Promise<void> {
    if (!input || typeof input !== 'object') throw problem(400, 'The brand is required.');
    const id = tenantOf(req);
    const [tenant, assets] = await Promise.all([this.tenant(id), this.assets(id)]);
    const brand: Json = tenant.brand && typeof tenant.brand === 'object' ? { ...tenant.brand } : {};
    const languages: string[] = brand.languages?.length ? brand.languages : [brand.defaultLanguage ?? 'en'];
    const perLanguage = (texts: unknown, what: string, max: number): Texts => {
      if (texts == null || typeof texts !== 'object') throw problem(400, `${what} is given per language.`);
      const out: Texts = {};
      for (const [lang, value] of Object.entries(texts as Json)) {
        if (!languages.includes(lang)) throw problem(400, `The business speaks [${languages.join(', ')}], not ${lang}.`);
        const v = text(value, what, max);
        if (v) out[lang] = v;
      }
      return out;
    };

    if (input.tagline !== undefined) brand.tagline = perLanguage(input.tagline, 'The tagline', LIMITS.line);
    if (input.subline !== undefined) brand.subline = perLanguage(input.subline, 'The line below it', LIMITS.text);
    if (input.contact !== undefined) {
      const c = input.contact ?? {};
      const email = text(c.email, 'The e-mail', LIMITS.line);
      if (email && !EMAIL.test(email)) throw problem(400, `${email} is not an e-mail address.`);
      brand.contact = {
        place: text(c.place, 'The place', LIMITS.line) || null,
        address: text(c.address, 'The address', LIMITS.text) || null,
        email: email || null,
        phone: text(c.phone, 'The phone', 40) || null,
      };
    }
    if (input.links !== undefined) {
      if (!Array.isArray(input.links)) throw problem(400, 'The links are a list.');
      const links: Texts = {};
      for (const l of input.links) {
        const label = text(l?.label, "A link's label", LIMITS.label);
        const url = text(l?.url, "A link's address", LIMITS.url);
        if (!label && !url) continue;
        if (!label) throw problem(400, `The link ${url} needs a label.`);
        if (!/^https:\/\/[^\s]+$/.test(url)) throw problem(400, `The link ${label} needs an address starting with https://.`);
        links[label] = url;
      }
      if (Object.keys(links).length > LIMITS.links) throw problem(400, `${LIMITS.links} links at most.`);
      brand.links = links;
    }
    if (input.bannerSeconds !== undefined) {
      const s = input.bannerSeconds;
      if (s != null && (!Number.isInteger(s) || s < 3 || s > 60)) throw problem(400, 'Each picture stays 3 to 60 seconds.');
      brand.bannerSeconds = s;
    }
    if (input.positions !== undefined) {
      const banners = bannersOf(assets);
      const current: string[] = brand.bannerPositions ?? [];
      const given = input.positions ?? {};
      for (const [name, p] of Object.entries(given)) {
        if (!banners.some((b) => b.name === name)) throw problem(400, `No header picture ${name}.`);
        if (p && !POSITION.test(p.trim())) throw problem(400, `${p} is not a part of a picture, e.g. 50% 30%.`);
      }
      brand.bannerPositions = trimPositions(banners.map((b, i) => (b.name in given ? given[b.name]?.trim() ?? '' : current[i] ?? '')));
    }

    if (input.texts !== undefined) {
      if (input.texts == null || typeof input.texts !== 'object') throw problem(400, "The site's texts are given per language.");
      const messages = await this.messages(id, assets);
      for (const [lang, texts] of Object.entries(input.texts)) {
        if (!languages.includes(lang)) throw problem(400, `The business speaks [${languages.join(', ')}], not ${lang}.`);
        const dictionary: Json = messages[lang] && typeof messages[lang] === 'object' ? messages[lang] : {};
        for (const [key, value] of Object.entries(texts ?? {})) {
          if (!SITE_TEXTS.includes(key)) throw problem(400, `${key} is not one of the site's texts the owner words.`);
          setKey(dictionary, key, text(value, 'A text of the site', key.endsWith('title') ? LIMITS.line : LIMITS.text));
        }
        if (Object.keys(dictionary).length > 0) messages[lang] = dictionary;
        else delete messages[lang];
      }
      await this.writeMessages(id, messages, assets);
    }

    await this.tenants.put(`/tenants/${seg(id)}`, { body: { ...tenant, brand } })
      .catch((f) => { throw relayDetail(f, TENANT_UNAVAILABLE); });
  }

  private async writeMessages(id: string, messages: Json, assets: Asset[]) {
    const path = `/tenants/${seg(id)}/assets/messages.json`;
    if (Object.keys(messages).length === 0) {
      if (assets.some((a) => a.name === 'messages.json')) {
        await this.tenants.delete(path).catch((f) => { throw relayDetail(f, TENANT_UNAVAILABLE); });
      }
      return;
    }
    const data = Buffer.from(`${JSON.stringify(messages, null, 2)}\n`, 'utf8');
    await this.tenants.put(path, { bytes: { contentType: 'application/json', data } })
      .catch((f) => { throw relayDetail(f, TENANT_UNAVAILABLE); });
  }

  /** A picture of the brand (its logo, icon or a header picture), to look at in the back office. */
  async picture(req: Request, name: string) {
    if (!LOGOS.includes(name) && !FAVICONS.includes(name) && !BANNER.test(name)) throw problem(404, `No picture ${name}.`);
    return this.tenants.bytes(`/tenants/${seg(tenantOf(req))}/assets/${seg(name)}`)
      .catch((f) => { throw isStatus(f, 404) ? problem(404, `No picture ${name}.`) : relayDetail(f, TENANT_UNAVAILABLE); });
  }

  /**
   * The logo: a PNG (the back office turns another picture into one); an SVG logo the operator gave makes way for it, as
   * does the icon of the former logo ({@link saveFavicon} brings the new one).
   */
  async saveLogo(req: Request, data: unknown) {
    const picture = checked(data);
    if (pictureType(picture) !== 'png') throw problem(415, 'The logo is a PNG picture.');
    const id = tenantOf(req);
    const assets = await this.assets(id);
    await this.put(id, 'logo.png', picture, 'png');
    for (const a of assets) if (a.name === 'logo.svg' || FAVICONS.includes(a.name)) await this.remove(id, a.name);
    this.changed();
    return this.get(req);
  }

  /** The icon of its sites' browser tabs, a PNG the back office draws from the logo; in place of any other. 409 without a logo. */
  async saveFavicon(req: Request, data: unknown) {
    const picture = checked(data);
    if (pictureType(picture) !== 'png') throw problem(415, 'The icon is a PNG picture.');
    const id = tenantOf(req);
    const assets = await this.assets(id);
    if (!assets.some((a) => LOGOS.includes(a.name))) throw problem(409, 'The icon is made from the logo: there is none.');
    await this.put(id, 'favicon.png', picture, 'png');
    for (const a of assets) if (FAVICONS.includes(a.name) && a.name !== 'favicon.png') await this.remove(id, a.name);
    this.changed();
    return this.get(req);
  }

  /** No logo: the business's initials, and no icon made from it. */
  async removeLogo(req: Request) {
    const id = tenantOf(req);
    for (const a of await this.assets(id)) if (LOGOS.includes(a.name) || FAVICONS.includes(a.name)) await this.remove(id, a.name);
    this.changed();
    return this.get(req);
  }

  /**
   * A header picture more, after the others (banner-2 after banner-1…); a single banner the business has becomes the
   * first of them. 409 when it has {@link MAX_BANNERS}.
   */
  async addBanner(req: Request, data: unknown) {
    const picture = checked(data);
    const type = pictureType(picture);
    if (!type) throw problem(415, 'A header picture is a JPEG, PNG or WebP picture.');
    const id = tenantOf(req);
    const [tenant, assets] = await Promise.all([this.tenant(id), this.assets(id)]);
    let banners = bannersOf(assets);
    if (banners.length >= MAX_BANNERS) throw problem(409, `${MAX_BANNERS} header pictures at most: remove one first.`);
    if (banners.length === 1 && !NUMBERED.test(banners[0].name)) {
      // the single banner becomes banner-1, so that the new one follows it
      const single = banners[0];
      const file = await this.tenants.bytes(`/tenants/${seg(id)}/assets/${seg(single.name)}`)
        .catch((f) => { throw relayDetail(f, TENANT_UNAVAILABLE); });
      await this.put(id, `banner-1.${ext(single.name)}`, file.data, ext(single.name));
      await this.remove(id, single.name);
      banners = [{ ...single, name: `banner-1.${ext(single.name)}` }];
    }
    const used = new Set(banners.map((b) => Number(NUMBERED.exec(b.name)![1])));
    const last = Math.max(0, ...used);
    const n = last < MAX_BANNERS ? last + 1 : [...Array(MAX_BANNERS).keys()].map((i) => i + 1).find((i) => !used.has(i))!;
    await this.put(id, `banner-${n}.${type}`, picture, type);
    await this.keepPositions(id, banners, bannersOf(await this.assets(id)));
    this.changed();
    return this.get(req);
  }

  /** Another picture in place of a header picture, in its place among them. */
  async replaceBanner(req: Request, name: string, data: unknown) {
    const picture = checked(data);
    const type = pictureType(picture);
    if (!type) throw problem(415, 'A header picture is a JPEG, PNG or WebP picture.');
    const id = tenantOf(req);
    const [tenant, assets] = await Promise.all([this.tenant(id), this.assets(id)]);
    const before = bannersOf(assets);
    if (!before.some((b) => b.name === name)) throw problem(404, `No header picture ${name}.`);
    const replacement = `${name.substring(0, name.lastIndexOf('.'))}.${type}`;
    await this.put(id, replacement, picture, type);
    if (replacement !== name) await this.remove(id, name);
    await this.keepPositions(id, before, bannersOf(await this.assets(id)), { [name]: replacement });
    this.changed();
    return this.get(req);
  }

  async removeBanner(req: Request, name: string) {
    const id = tenantOf(req);
    const [tenant, assets] = await Promise.all([this.tenant(id), this.assets(id)]);
    const before = bannersOf(assets);
    if (!before.some((b) => b.name === name)) throw problem(404, `No header picture ${name}.`);
    await this.remove(id, name);
    await this.keepPositions(id, before, bannersOf(await this.assets(id)));
    this.changed();
    return this.get(req);
  }

  /** The positions follow their pictures (pta-tenant keeps them in the pictures' order). */
  private async keepPositions(id: string, before: Asset[], after: Asset[], renamed: Record<string, string> = {}) {
    await this.again(async () => {
      const tenant = await this.tenant(id);
      const old: string[] = tenant.brand?.bannerPositions ?? [];
      const byName = new Map(before.map((b, i) => [renamed[b.name] ?? b.name, old[i] ?? '']));
      const positions = trimPositions(after.map((b) => byName.get(b.name) ?? ''));
      if (positions.join('|') === trimPositions(old).join('|')) return;
      const brand = { ...(tenant.brand ?? {}), bannerPositions: positions };
      await this.tenants.put(`/tenants/${seg(id)}`, { body: { ...tenant, brand } })
        .catch((f) => { throw relayDetail(f, TENANT_UNAVAILABLE); });
    });
  }

  private async put(id: string, name: string, data: Buffer, type: string) {
    await this.tenants.put(`/tenants/${seg(id)}/assets/${seg(name)}`, { bytes: { contentType: TYPES[type], data } })
      .catch((f) => { throw relayDetail(f, TENANT_UNAVAILABLE); });
  }

  private async remove(id: string, name: string) {
    await this.tenants.delete(`/tenants/${seg(id)}/assets/${seg(name)}`)
      .catch((f) => { if (!isStatus(f, 404)) throw relayDetail(f, TENANT_UNAVAILABLE); });
  }
}

/** Positions without the empty ones at the end; an empty one in between stays (the picture's default). */
function trimPositions(positions: string[]): string[] {
  const out = [...positions];
  while (out.length > 0 && !out[out.length - 1]) out.pop();
  return out;
}

function checked(data: unknown): Buffer {
  if (!Buffer.isBuffer(data) || data.length === 0) throw problem(400, 'The picture is empty.');
  if (data.length > MAX_PICTURE) throw problem(413, 'A picture is 10 MB at most.');
  return data;
}

/** The owner's brand routes, under /brand of the back office's API. */
export function brandRoutes(api: Router, editor: BrandEditor) {
  const raw = express.raw({ type: () => true, limit: MAX_PICTURE });
  api.get('/brand', async (req, res) => { res.json(await editor.get(req)); });
  api.put('/brand', async (req, res) => { res.json(await editor.save(req, req.body)); });
  /** a picture of the brand, served inert */
  api.get('/brand/pictures/:name', async (req, res) => {
    const file = await editor.picture(req, String(req.params.name));
    res.set({
      'Content-Type': TYPES[ext(String(req.params.name))] ?? 'application/octet-stream',
      'Content-Security-Policy': "default-src 'none'; style-src 'unsafe-inline'; sandbox",
      'X-Content-Type-Options': 'nosniff',
      'Cache-Control': 'private, no-cache',
    }).send(file.data);
  });
  api.put('/brand/logo', raw, async (req, res) => { res.json(await editor.saveLogo(req, req.body)); });
  api.delete('/brand/logo', async (req, res) => { res.json(await editor.removeLogo(req)); });
  api.put('/brand/favicon', raw, async (req, res) => { res.json(await editor.saveFavicon(req, req.body)); });
  api.post('/brand/banners', raw, async (req, res) => { res.json(await editor.addBanner(req, req.body)); });
  api.put('/brand/banners/:name', raw, async (req, res) => {
    res.json(await editor.replaceBanner(req, String(req.params.name), req.body));
  });
  api.delete('/brand/banners/:name', async (req, res) => { res.json(await editor.removeBanner(req, String(req.params.name))); });
}
