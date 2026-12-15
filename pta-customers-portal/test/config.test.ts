import { fileURLToPath } from 'node:url';
import path from 'node:path';
import { describe, expect, it } from 'vitest';
import { brandSettings, parseProperties } from '../src/config.ts';

// made-up businesses (the real instances stay out of the repository)
const INSTANCES = fileURLToPath(new URL('./instances/', import.meta.url));

describe("a site's brand settings", () => {
  it("are read from an instance's properties file", () => {
    const file = path.join(INSTANCES, 'alpha-fitness/application.properties');
    const brand = brandSettings({ PTA_BRAND_PROPERTIES: file });
    expect(brand).toMatchObject({ name: 'Alpha Fitness', defaultLanguage: 'pt', currency: 'EUR', languages: ['pt', 'fr', 'de', 'en'],
      tagline: { pt: 'Mexa-se todos os dias.' }, bannerSeconds: 6 });
    expect(brand.bannerPositions).toHaveLength(3);
  });

  it('let the variables win, and an empty setting of the file remove the built-in one', () => {
    const file = path.join(INSTANCES, 'beta-studio/application.properties');
    const brand = brandSettings({ PTA_BRAND_PROPERTIES: file, PTA_BRAND_CURRENCY: 'EUR', PTA_BRAND_ASSETS_DIR: '/srv/brand' });
    expect(brand).toMatchObject({ name: 'Beta Studio', currency: 'EUR', assetsDir: '/srv/brand', defaultLanguage: 'fr' });
    expect(brand.links).toEqual({ LinkedIn: 'https://www.linkedin.com/company/beta-studio-example/' });
    expect(brand.contact).toEqual({ place: 'Beta Studio · Dance' });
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
