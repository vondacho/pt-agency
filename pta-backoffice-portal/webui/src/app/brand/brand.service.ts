import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { firstValueFrom } from 'rxjs';

export type Texts = Partial<Record<string, string>>;

/** The texts of the business's site its owner words, per language (the site's own when empty). */
export const SITE_TEXTS = ['home.title', 'home.intro', 'shop.lead', 'info.contactIntro'] as const;
export type SiteText = (typeof SITE_TEXTS)[number];

export interface Contact {
  place?: string | null;
  address?: string | null;
  email?: string | null;
  phone?: string | null;
}

export interface Link {
  label: string;
  url: string;
}

export interface Picture {
  name: string;
  size: number;
  width?: number | null;
  height?: number | null;
  /** the part of a header picture kept in view, e.g. "50% 30%" */
  position?: string | null;
}

/** The business's brand, as its owner words and pictures it. */
export interface Brand {
  name: string;
  languages: string[];
  defaultLanguage: string;
  tagline: Texts;
  subline: Texts;
  contact: Contact;
  links: Link[];
  bannerSeconds?: number | null;
  texts: Record<string, Partial<Record<SiteText, string>>>;
  logo?: Picture | null;
  /** the icon of its sites' browser tabs, made from the logo */
  favicon?: Picture | null;
  banners: Picture[];
  maxBanners: number;
}

export interface BrandInput {
  tagline: Texts;
  subline: Texts;
  contact: Contact;
  links: Link[];
  bannerSeconds: number | null;
  positions: Record<string, string>;
  texts: Record<string, Partial<Record<SiteText, string>>>;
}

const PICTURE = { headers: { 'Content-Type': 'application/octet-stream' } };

@Injectable({ providedIn: 'root' })
export class BrandService {
  private readonly http = inject(HttpClient);

  get(): Promise<Brand> {
    return firstValueFrom(this.http.get<Brand>('/api/brand'));
  }

  /** Saves what is given; what is left out stays. */
  save(input: Partial<BrandInput>): Promise<Brand> {
    return firstValueFrom(this.http.put<Brand>('/api/brand', input));
  }

  saveLogo(png: Blob): Promise<Brand> {
    return firstValueFrom(this.http.put<Brand>('/api/brand/logo', png, PICTURE));
  }

  removeLogo(): Promise<Brand> {
    return firstValueFrom(this.http.delete<Brand>('/api/brand/logo'));
  }

  saveFavicon(png: Blob): Promise<Brand> {
    return firstValueFrom(this.http.put<Brand>('/api/brand/favicon', png, PICTURE));
  }

  /** A picture of the brand, as saved. */
  picture(name: string, v: number): Promise<Blob> {
    return firstValueFrom(this.http.get(this.pictureUrl(name, v), { responseType: 'blob' }));
  }

  addBanner(picture: Blob): Promise<Brand> {
    return firstValueFrom(this.http.post<Brand>('/api/brand/banners', picture, PICTURE));
  }

  replaceBanner(name: string, picture: Blob): Promise<Brand> {
    return firstValueFrom(this.http.put<Brand>(`/api/brand/banners/${encodeURIComponent(name)}`, picture, PICTURE));
  }

  removeBanner(name: string): Promise<Brand> {
    return firstValueFrom(this.http.delete<Brand>(`/api/brand/banners/${encodeURIComponent(name)}`));
  }

  /** Where the back office shows a picture of the brand; {@code v} changes once it changed. */
  pictureUrl(name: string, v: number): string {
    return `/api/brand/pictures/${encodeURIComponent(name)}?v=${v}`;
  }
}

/** The largest picture the back office sends as it is; a larger one is made smaller first. */
export const MAX_PICTURE = 10 * 1024 * 1024;
const LOGO_SIDE = 512;
const BANNER_SIDE = 2400;
const ICON_SIDE = 192;

interface Drawable {
  source: CanvasImageSource;
  width: number;
  height: number;
  /** drawn at any size without loss (SVG) */
  scalable: boolean;
  close(): void;
}

/** The picture, ready to draw. An SVG goes through an image: browsers make no bitmap of one. */
async function open(file: Blob): Promise<Drawable> {
  if (!file.type.startsWith('image/svg')) {
    const bitmap = await createImageBitmap(file);
    return { source: bitmap, width: bitmap.width, height: bitmap.height, scalable: false, close: () => bitmap.close() };
  }
  const url = URL.createObjectURL(file);
  try {
    const image = new Image();
    image.src = url;
    await image.decode();
    // an SVG without a size of its own: a square
    const width = image.naturalWidth || LOGO_SIDE;
    return { source: image, width, height: image.naturalHeight || width, scalable: true, close: () => URL.revokeObjectURL(url) };
  } catch (failure) {
    URL.revokeObjectURL(url);
    throw failure;
  }
}

/**
 * The picture drawn again, in the type given: at most {@code side} pixels wide or high; {@code square}, in the middle of a
 * square of that side, transparent around it.
 */
async function redraw(file: Blob, side: number, type: 'image/png' | 'image/jpeg', square = false): Promise<Blob> {
  const picture = await open(file);
  const fit = side / Math.max(picture.width, picture.height);
  const scale = square || picture.scalable ? fit : Math.min(1, fit);
  const width = Math.max(1, Math.round(picture.width * scale));
  const height = Math.max(1, Math.round(picture.height * scale));
  const canvas = document.createElement('canvas');
  canvas.width = square ? side : width;
  canvas.height = square ? side : height;
  const pen = canvas.getContext('2d')!;
  pen.imageSmoothingQuality = 'high';
  pen.drawImage(picture.source, Math.round((canvas.width - width) / 2), Math.round((canvas.height - height) / 2), width, height);
  picture.close();
  return new Promise((resolve, reject) =>
    canvas.toBlob(b => (b ? resolve(b) : reject(new Error('picture'))), type, 0.88));
}

/** The logo as the portals take it: a PNG, at most 512 pixels a side (another picture is turned into one). */
export async function asLogo(file: File): Promise<Blob> {
  return file.type === 'image/png' && file.size <= MAX_PICTURE ? file : redraw(file, LOGO_SIDE, 'image/png');
}

/** The icon of the browser's tab, drawn from the logo: a square PNG. */
export async function asFavicon(logo: Blob): Promise<Blob> {
  return redraw(logo, ICON_SIDE, 'image/png', true);
}

/** A header picture as the portals take it: a JPEG, PNG or WebP of 10 MB at most (else a smaller JPEG). */
export async function asBanner(file: File): Promise<Blob> {
  const taken = ['image/jpeg', 'image/png', 'image/webp'].includes(file.type);
  return taken && file.size <= MAX_PICTURE ? file : redraw(file, BANNER_SIDE, 'image/jpeg');
}
