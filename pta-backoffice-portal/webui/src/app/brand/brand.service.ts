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

/** The picture drawn again: at most {@code side} pixels wide or high, in the type given. */
async function redraw(file: Blob, side: number, type: 'image/png' | 'image/jpeg'): Promise<Blob> {
  const bitmap = await createImageBitmap(file);
  const scale = Math.min(1, side / Math.max(bitmap.width, bitmap.height));
  const canvas = document.createElement('canvas');
  canvas.width = Math.round(bitmap.width * scale);
  canvas.height = Math.round(bitmap.height * scale);
  canvas.getContext('2d')!.drawImage(bitmap, 0, 0, canvas.width, canvas.height);
  bitmap.close();
  return new Promise((resolve, reject) =>
    canvas.toBlob(b => (b ? resolve(b) : reject(new Error('picture'))), type, 0.88));
}

/** The logo as the portals take it: a PNG, at most 512 pixels a side (another picture is turned into one). */
export async function asLogo(file: File): Promise<Blob> {
  return file.type === 'image/png' && file.size <= MAX_PICTURE ? file : redraw(file, LOGO_SIDE, 'image/png');
}

/** A header picture as the portals take it: a JPEG, PNG or WebP of 10 MB at most (else a smaller JPEG). */
export async function asBanner(file: File): Promise<Blob> {
  const taken = ['image/jpeg', 'image/png', 'image/webp'].includes(file.type);
  return taken && file.size <= MAX_PICTURE ? file : redraw(file, BANNER_SIDE, 'image/jpeg');
}
