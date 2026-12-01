import { signal } from '@angular/core';

import { override } from '../i18n/i18n';

/** This instance's brand, as served by `GET /api/brand` (see BrandResource): read once, before the app starts. */
export interface Brand {
  name: string;
  /** The header's tagline and subline per language; a missing language keeps the site's own words. */
  tagline?: Record<string, string>;
  subline?: Record<string, string>;
  /** The currency of the prices (ISO code), e.g. CHF or EUR. */
  currency: string;
  defaultLanguage: string;
  languages: string[];
  contact: { place?: string; address?: string; email?: string; phone?: string };
  links?: { label: string; url: string }[];
  /** Absent: the brand's initials are shown. */
  logo?: string;
  banner?: string;
  /** The header's pictures in their order, each with the part kept in view; several fade into each other. */
  banners?: { url: string; position?: string; width?: number; height?: number }[];
  /** How long each of several banners stays, in seconds. */
  bannerSeconds?: number;
  favicon?: string;
  /** URL of the instance's own wording (messages.json), absent: the site's. */
  messages?: string;
}

/** The built-in brand, until the instance's is read (and in tests). */
export const DEFAULT_BRAND: Brand = {
  name: 'PT Agency',
  currency: 'CHF',
  defaultLanguage: 'en',
  languages: ['fr', 'en', 'es', 'pt', 'de'],
  contact: { place: 'PT Agency studio', address: 'Rue du Lac 12\n1003 Lausanne' },
  banner: '/brand/banner.svg',
  banners: [{ url: '/brand/banner.svg' }],
  bannerSeconds: 6,
  favicon: '/brand/favicon.ico',
};

const current = signal<Brand>(DEFAULT_BRAND);

export const brand = current.asReadonly();

export function setBrand(value: Brand): void {
  current.set(value);
}

/** "François Marques" → "FM"; a leading acronym stays as it is: "PT Agency" → "PT" */
export function initials(name: string): string {
  const words = name.split(/\s+/).filter(Boolean);
  if (words.length && /^[A-Z]{2,3}$/.test(words[0])) return words[0];
  return words.slice(0, 2).map(part => part[0].toUpperCase()).join('');
}

/** Reads the instance's brand; the built-in one when the server cannot tell. */
export async function loadBrand(fetcher: typeof fetch = fetch): Promise<Brand> {
  try {
    const response = await fetcher('/api/brand', { headers: { Accept: 'application/json' } });
    if (response.ok) setBrand({ ...DEFAULT_BRAND, ...((await response.json()) as Partial<Brand>) });
  } catch {
    // offline or server down: the built-in brand
  }
  const messages = current().messages;
  if (messages) {
    try {
      const response = await fetcher(messages, { headers: { Accept: 'application/json' } });
      if (response.ok) override((await response.json()) as Record<string, object>);
    } catch {
      // the site's own wording
    }
  }
  return current();
}
