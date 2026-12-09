import { mkdtempSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import path from 'node:path';
import request from 'supertest';
import { afterAll, beforeAll, beforeEach, describe, expect, it } from 'vitest';
import { BUILT_IN_BRAND, site, type Site } from './setup.ts';

/** A PNG's header of that size (enough for its size to be read). */
function png(width: number, height: number): Buffer {
  const b = Buffer.alloc(33);
  b.writeUInt32BE(0x89504e47, 0);
  b.writeUInt32BE(0x0d0a1a0a, 4);
  b.writeUInt32BE(13, 8);
  b.write('IHDR', 12, 'latin1');
  b.writeUInt32BE(width, 16);
  b.writeUInt32BE(height, 20);
  return b;
}

describe('the built-in brand', () => {
  let s: Site;
  beforeAll(async () => { s = await site(); });
  afterAll(() => s.stub.close());

  it('is public, with the default files', async () => {
    const brand = await request(s.app).get('/api/brand');
    expect(brand.status).toBe(200);
    expect(brand.body).toMatchObject({ name: 'PT Agency', currency: 'CHF', defaultLanguage: 'en', languages: ['fr', 'en', 'es', 'pt', 'de'],
      contact: { place: 'PT Agency studio', address: 'Rue du Lac 12\n1003 Lausanne' }, banner: '/brand/banner.svg',
      bannerSeconds: 6, favicon: '/brand/favicon.ico' });
    expect(brand.body.banners.map((b: any) => b.url)).toEqual(['/brand/banner.svg']);
    expect(brand.body.logo).toBeUndefined();
  });

  it('serves the default files', async () => {
    const banner = await request(s.app).get('/brand/banner.svg');
    expect([banner.status, banner.type]).toEqual([200, 'image/svg+xml']);
    expect((await request(s.app).get('/brand/theme.css')).headers['content-type']).toMatch(/^text\/css/);
    expect((await request(s.app).get('/brand/banner')).status).toBe(200);
  });

  it('serves only known files', async () => {
    for (const file of ['logo.png', 'application.properties', '..%2Fapplication.properties', '.hidden.css', 'logo']) {
      expect((await request(s.app).get(`/brand/${file}`)).status).toBe(404);
    }
  });
});

/** Another coach's site: its own name, texts, languages and files, the defaults for what it lacks. */
describe("a site's own brand", () => {
  let s: Site;
  beforeAll(async () => {
    const dir = mkdtempSync(path.join(tmpdir(), 'brand-'));
    writeFileSync(path.join(dir, 'logo.svg'), "<svg xmlns='http://www.w3.org/2000/svg'/>");
    writeFileSync(path.join(dir, 'banner-1.svg'), "<svg xmlns='http://www.w3.org/2000/svg'/>");
    writeFileSync(path.join(dir, 'banner-2.png'), png(40, 30));
    writeFileSync(path.join(dir, 'theme.css'), ':root { --accent: #c2410c; }');
    writeFileSync(path.join(dir, 'messages.json'), '{"pt": {"home": {"title": "Treine comigo"}}}');
    s = await site({ brand: { ...BUILT_IN_BRAND, name: 'François Marques', defaultLanguage: 'pt', currency: 'eur',
      languages: ['pt', 'fr', 'de', 'en'], tagline: { pt: 'Invista na sua saúde' },
      contact: { place: 'François Marques, personal trainer', email: 'contact@example.test' },
      links: { Instagram: 'https://www.instagram.com/example' }, assetsDir: dir, bannerSeconds: 8, bannerPositions: ['60% 25%'] } });
  });
  afterAll(() => s.stub.close());

  it('is served', async () => {
    const brand = await request(s.app).get('/api/brand');
    expect(brand.body).toMatchObject({ name: 'François Marques', defaultLanguage: 'pt', currency: 'EUR', languages: ['pt', 'fr', 'de', 'en'],
      tagline: { pt: 'Invista na sua saúde' }, contact: { email: 'contact@example.test' }, links: [{ label: 'Instagram' }],
      logo: '/brand/logo.svg', banner: '/brand/banner-1.svg', bannerSeconds: 8, messages: '/brand/messages.json' });
    expect(brand.body.banners).toEqual([{ url: '/brand/banner-1.svg', position: '60% 25%' }, { url: '/brand/banner-2.png', width: 40, height: 30 }]);
  });

  it('overrides the defaults with its files', async () => {
    expect((await request(s.app).get('/brand/theme.css')).text).toBe(':root { --accent: #c2410c; }');
    expect((await request(s.app).get('/brand/logo.svg')).status).toBe(200);
    expect((await request(s.app).get('/brand/logo')).type).toBe('image/svg+xml');
    expect((await request(s.app).get('/brand/favicon.ico')).status).toBe(200);
    const messages = await request(s.app).get('/brand/messages.json');
    expect([messages.type, messages.body.pt.home.title]).toEqual(['application/json', 'Treine comigo']);
  });
});

/** One site for every business: the host it is reached at names the business, its brand comes from pta-tenant. */
describe('the brand of the host', () => {
  const LUISA = 'luisa-castaneda.localhost';
  let s: Site;
  beforeAll(async () => { s = await site({ tenant: undefined }); });
  afterAll(() => s.stub.close());
  beforeEach(() => {
    s.stub.reset();
    s.resolver.forget();
    s.stub.on('GET', `/tenants/by-host/${LUISA}`, { json: { id: 'luisa-castaneda', name: 'Luisa Castañeda', status: 'ACTIVE', currency: 'CHF',
      offerings: ['GROUP_CLASSES', 'PASSES'], brand: { tagline: { fr: 'Bougez avec Luisa' }, subline: {}, defaultLanguage: 'fr',
        languages: ['fr', 'en'], contact: { place: 'Salle de danse', email: 'luisa@example.test' },
        links: { Instagram: 'https://instagram.example/luisa', Facebook: 'https://facebook.example/luisa' },
        bannerSeconds: 8, bannerPositions: ['50% 30%'] } } }, { portal: 'WWW' });
    s.stub.on('GET', '/tenants/luisa-castaneda/assets', { json: [
      { name: 'logo.png', contentType: 'image/png', size: 3 }, { name: 'banner.jpg', contentType: 'image/jpeg', size: 10, width: 1600, height: 900 }] });
    s.stub.on('GET', '/tenants/luisa-castaneda/assets/logo.png', { body: Buffer.from([1, 2, 3]), type: 'image/png' });
    s.stub.on('GET', '/tenants/luisa-castaneda/assets/banner.jpg', { body: Buffer.from([0xff, 0xd8]), type: 'image/jpeg' });
  });

  it("is the host's business", async () => {
    const brand = await request(s.app).get('/api/brand').set('Host', `${LUISA}:8081`);
    expect(brand.status).toBe(200);
    expect(brand.body).toMatchObject({ name: 'Luisa Castañeda', currency: 'CHF', defaultLanguage: 'fr', languages: ['fr', 'en'],
      tagline: { fr: 'Bougez avec Luisa' }, contact: { place: 'Salle de danse' }, logo: '/brand/logo.png', bannerSeconds: 8,
      offerings: ['GROUP_CLASSES', 'PASSES'] });
    expect(brand.body.links.map((l: any) => l.label)).toEqual(['Instagram', 'Facebook']);
    expect(brand.body.banners).toEqual([{ url: '/brand/banner.jpg', width: 1600, height: 900, position: '50% 30%' }]);
  });

  it('serves the logo and banner whatever their kind, for the sign-in pages', async () => {
    expect((await request(s.app).get('/brand/logo').set('Host', LUISA)).type).toBe('image/png');
    expect((await request(s.app).get('/brand/banner').set('Host', LUISA)).type).toBe('image/jpeg');
    expect((await request(s.app).get('/brand/logo').set('Host', 'nobody.example')).status).toBe(404);
  });

  it('has no site at a host no business answers at', async () => {
    expect((await request(s.app).get('/api/brand').set('Host', 'nobody.example')).status).toBe(404);
    expect((await request(s.app).get('/brand/logo.svg').set('Host', 'nobody.example')).status).toBe(404);
  });

  it("serves the business's files from pta-tenant and the defaults for the others", async () => {
    const logo = await request(s.app).get('/brand/logo.png').set('Host', LUISA);
    expect([logo.status, [...logo.body]]).toEqual([200, [1, 2, 3]]);
    expect(logo.headers['cache-control']).toBe('public, max-age=300');
    expect((await request(s.app).get('/brand/theme.css').set('Host', LUISA)).headers['content-type']).toMatch(/text\/css/);
  });

  it('asks the registry once per host', async () => {
    await request(s.app).get('/api/brand').set('Host', LUISA);
    await request(s.app).get('/api/brand').set('Host', LUISA.toUpperCase());
    await request(s.app).get('/brand/logo.png').set('Host', LUISA);
    expect(s.stub.received('GET', `/tenants/by-host/${LUISA}`)).toHaveLength(1);
  });
});
