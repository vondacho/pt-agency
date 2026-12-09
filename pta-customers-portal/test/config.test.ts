import { fileURLToPath } from 'node:url';
import path from 'node:path';
import { describe, expect, it } from 'vitest';
import { brandSettings, parseProperties } from '../src/config.ts';

const INSTANCES = fileURLToPath(new URL('../../instances/', import.meta.url));

describe("a site's brand settings", () => {
  it("are read from an instance's properties file", () => {
    const file = path.join(INSTANCES, 'francois-marques/application.properties');
    const brand = brandSettings({ PTA_BRAND_PROPERTIES: file });
    expect(brand).toMatchObject({ name: 'François Marques', defaultLanguage: 'pt', currency: 'EUR', languages: ['pt', 'fr', 'de', 'en'],
      tagline: { pt: 'Invista na sua saúde.' }, bannerSeconds: 6 });
    expect(brand.bannerPositions).toHaveLength(7);
  });

  it('let the variables win, and an empty setting of the file remove the built-in one', () => {
    const file = path.join(INSTANCES, 'luisa-castaneda/application.properties');
    const brand = brandSettings({ PTA_BRAND_PROPERTIES: file, PTA_BRAND_CURRENCY: 'EUR', PTA_BRAND_ASSETS_DIR: '/srv/brand' });
    expect(brand).toMatchObject({ name: 'Luisa Castañeda', currency: 'EUR', assetsDir: '/srv/brand', defaultLanguage: 'fr' });
    expect(brand.links).toEqual({ LinkedIn: 'https://www.linkedin.com/in/lc-impact/' });
    expect(brand.contact).toEqual({ place: 'Luisa Castañeda · Zumba' });
  });

  it('are the built-in ones without any', () => {
    expect(brandSettings({})).toMatchObject({ name: 'PT Agency', currency: 'CHF', languages: ['fr', 'en', 'es', 'pt', 'de'],
      contact: { place: 'PT Agency studio', address: 'Rue du Lac 12\n1003 Lausanne' } });
  });

  it('read Java properties', () => {
    expect(parseProperties('# c\n! c\na = 1\nb:2\nc 3\nd=line\\\n   continued\ne=caf\\u00e9\\nnext\nf=\npta.brand.links.Instagram=https://x/y')).toEqual({
      a: '1', b: '2', c: '3', d: 'linecontinued', e: 'café\nnext', f: '', 'pta.brand.links.Instagram': 'https://x/y' });
  });
});
