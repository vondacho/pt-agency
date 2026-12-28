import request from 'supertest';
import { afterAll, beforeAll, beforeEach, describe, expect, it } from 'vitest';
import { backOffice } from './setup.ts';

const PNG = Buffer.from([0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a, 1, 2]);
const JPEG = Buffer.from([0xff, 0xd8, 0xff, 0xe0, 1, 2]);
const SVG = Buffer.from('<svg xmlns="http://www.w3.org/2000/svg"><script>alert(1)</script></svg>');

/** The owner words and pictures the business's brand in the back office: pta-tenant keeps it. */
describe("the owner's brand", () => {
  let bo: Awaited<ReturnType<typeof backOffice>>;
  let owner: string;
  let staff: string;
  /** pta-tenant, faked: the business and its files */
  let tenant: Record<string, any>;
  let files: Map<string, Buffer>;

  beforeAll(async () => {
    bo = await backOffice();
    owner = bo.as('fabien', { 'fabien-gerard': ['owner'] });
    staff = bo.as('dana', { 'fabien-gerard': ['staff'] });
  });
  afterAll(() => bo.stub.close());
  beforeEach(() => {
    bo.stub.reset();
    tenant = {
      id: 'fabien-gerard', name: 'Fabien Gérard', status: 'ACTIVE', currency: 'EUR', hosts: [{ host: 'fm.test', portal: 'WWW' }],
      brand: { languages: ['pt', 'fr'], defaultLanguage: 'pt', tagline: { pt: 'Invista na sua saúde.' }, bannerPositions: ['40% 25%'],
        links: { Instagram: 'https://instagram.com/fm' } },
    };
    files = new Map([
      ['logo.svg', SVG],
      ['banner.jpg', JPEG],
      ['theme.css', Buffer.from(':root {}')],
      ['messages.json', Buffer.from(JSON.stringify({ fr: { home: { title: 'Avec Fabien' }, footer: { agency: 'Fabien' } } }))],
    ]);
    const type = (name: string) => ({ svg: 'image/svg+xml', jpg: 'image/jpeg', png: 'image/png', css: 'text/css', json: 'application/json' })[
      name.split('.').pop()!] ?? 'application/octet-stream';
    bo.stub.on('GET', '/tenants/fabien-gerard', () => ({ json: tenant }));
    bo.stub.on('PUT', '/tenants/fabien-gerard', (r) => { tenant = r.body; return { json: tenant }; });
    bo.stub.on('GET', '/tenants/fabien-gerard/assets', () => ({
      json: [...files.entries()].map(([name, data]) => ({ name, contentType: type(name), size: data.length })) }));
    bo.stub.on('GET', /^\/tenants\/fabien-gerard\/assets\/[^/]+$/, (r) => {
      const data = files.get(r.path.split('/').pop()!);
      return data ? { body: data, type: type(r.path) } : { status: 404 };
    });
    bo.stub.on('PUT', /^\/tenants\/fabien-gerard\/assets\/[^/]+$/, (r) => {
      const name = r.path.split('/').pop()!;
      files.set(name, r.raw);
      return { json: { name, contentType: r.headers['content-type'], size: r.raw.length } };
    });
    bo.stub.on('DELETE', /^\/tenants\/fabien-gerard\/assets\/[^/]+$/, (r) => {
      files.delete(r.path.split('/').pop()!);
      return { status: 204 };
    });
  });

  const send = (method: 'put' | 'post' | 'delete', path: string, who = owner) =>
    request(bo.app)[method](path).set('Cookie', who).set('X-PTA-Request', '1');
  const picture = (method: 'put' | 'post', path: string, data: Buffer) =>
    send(method, path).set('Content-Type', 'application/octet-stream').send(data);

  /** As pta-tenant: a change of a business read at an older version is refused; {@code meanwhile} comes before the first. */
  function versioned(meanwhile: () => void, times = 1) {
    tenant.version = 1;
    bo.stub.on('PUT', '/tenants/fabien-gerard', (r) => {
      if (times-- > 0) {
        meanwhile();
        tenant = { ...tenant, version: tenant.version + 1 };
      }
      if (r.body.version !== tenant.version) return { status: 412, json: { detail: 'fabien-gerard was changed meanwhile' } };
      tenant = { ...r.body, version: tenant.version + 1 };
      return { json: tenant };
    });
  }

  it('keeps what the operator changes while the owner saves', async () => {
    versioned(() => { tenant = { ...tenant, status: 'SUSPENDED' }; });
    expect((await send('put', '/api/brand').send({ tagline: { fr: 'Bougez' } })).status).toBe(200);
    expect(tenant.status).toBe('SUSPENDED');
    expect(tenant.brand.tagline).toEqual({ fr: 'Bougez' });

    // a header picture removed: its position goes, the operator's change stays
    versioned(() => { tenant = { ...tenant, status: 'ACTIVE' }; });
    expect((await send('delete', '/api/brand/banners/banner.jpg')).status).toBe(200);
    expect(tenant.status).toBe('ACTIVE');
    expect(tenant.brand.bannerPositions).toEqual([]);
  });

  it('gives up, and says so, when the business keeps changing', async () => {
    versioned(() => {}, 99);
    const res = await send('put', '/api/brand').send({ tagline: { fr: 'Bougez' } });
    expect(res.status).toBe(412);
    expect(res.body.detail).toContain('changed meanwhile');
    expect(bo.stub.received('PUT', '/tenants/fabien-gerard')).toHaveLength(3);
  });

  it('is for the owner only', async () => {
    expect((await request(bo.app).get('/api/brand').set('Cookie', staff)).status).toBe(403);
    expect((await send('put', '/api/brand', staff).send({ tagline: { pt: 'x' } })).status).toBe(403);
    expect(tenant.brand.tagline).toEqual({ pt: 'Invista na sua saúde.' });
  });

  it('shows the brand: its words, the texts of its site per language, its logo and header pictures', async () => {
    const res = await request(bo.app).get('/api/brand').set('Cookie', owner);
    expect(res.status).toBe(200);
    expect(res.body).toMatchObject({
      languages: ['pt', 'fr'], defaultLanguage: 'pt', tagline: { pt: 'Invista na sua saúde.' },
      links: [{ label: 'Instagram', url: 'https://instagram.com/fm' }],
      texts: { fr: { 'home.title': 'Avec Fabien', 'home.intro': '' }, pt: { 'home.title': '' } },
      logo: { name: 'logo.svg' },
      banners: [{ name: 'banner.jpg', position: '40% 25%' }],
      maxBanners: 9,
    });
  });

  it("saves the words, and the site's texts in its messages.json without touching the others", async () => {
    const res = await send('put', '/api/brand').send({
      tagline: { pt: 'Treino à medida', fr: ' Investis dans ta santé ' },
      contact: { place: 'Lisboa', email: 'fm@example.pt' },
      links: [{ label: 'Instagram', url: 'https://instagram.com/fm2' }, { label: '', url: '' }],
      texts: { fr: { 'home.title': '', 'home.intro': 'Bienvenue' }, pt: { 'shop.lead': 'Escolha o seu plano.' } },
    });
    expect(res.status).toBe(200);
    expect(tenant.brand).toMatchObject({
      tagline: { pt: 'Treino à medida', fr: 'Investis dans ta santé' }, contact: { place: 'Lisboa', email: 'fm@example.pt' },
      links: { Instagram: 'https://instagram.com/fm2' }, bannerPositions: ['40% 25%'], languages: ['pt', 'fr'],
    });
    // the rest of the business stays as it was
    expect(tenant.hosts).toEqual([{ host: 'fm.test', portal: 'WWW' }]);
    expect(JSON.parse(files.get('messages.json')!.toString())).toEqual({
      fr: { home: { intro: 'Bienvenue' }, footer: { agency: 'Fabien' } },
      pt: { shop: { lead: 'Escolha o seu plano.' } },
    });
    expect(res.body.texts.fr['home.intro']).toBe('Bienvenue');
  });

  it('refuses what is not the business\'s to word', async () => {
    const refused = async (body: object) => (await send('put', '/api/brand').send(body)).body.detail;
    expect(await refused({ tagline: { de: 'x' } })).toBe('The business speaks [pt, fr], not de.');
    expect(await refused({ texts: { fr: { 'footer.agency': 'x' } } })).toBe('footer.agency is not one of the site\'s texts the owner words.');
    expect(await refused({ links: [{ label: 'Site', url: 'javascript:alert(1)' }] })).toBe('The link Site needs an address starting with https://.');
    expect(await refused({ contact: { email: 'nobody' } })).toBe('nobody is not an e-mail address.');
    expect(await refused({ positions: { 'banner.jpg': 'center' } })).toBe('center is not a part of a picture, e.g. 50% 30%.');
    expect(await refused({ tagline: { pt: 'x'.repeat(201) } })).toBe('The tagline is 200 characters at most.');
    expect(tenant.brand.tagline).toEqual({ pt: 'Invista na sua saúde.' });
  });

  it('takes a PNG logo, in place of the SVG one', async () => {
    expect((await picture('put', '/api/brand/logo', JPEG)).status).toBe(415);
    const res = await picture('put', '/api/brand/logo', PNG);
    expect(res.status).toBe(200);
    expect(files.get('logo.png')).toEqual(PNG);
    expect(files.has('logo.svg')).toBe(false);
    expect(res.body.logo).toMatchObject({ name: 'logo.png' });
    expect((await send('delete', '/api/brand/logo')).body.logo).toBeUndefined();
    expect(files.has('logo.png')).toBe(false);
  });

  it('keeps the icon made from the logo, in place of the former', async () => {
    files.set('favicon.svg', SVG);
    expect((await request(bo.app).get('/api/brand').set('Cookie', owner)).body.favicon).toMatchObject({ name: 'favicon.svg' });
    // another logo: the icon of the former one goes
    expect((await picture('put', '/api/brand/logo', PNG)).body.favicon).toBeUndefined();
    expect(files.has('favicon.svg')).toBe(false);

    files.set('favicon.ico', PNG);
    expect((await picture('put', '/api/brand/favicon', JPEG)).status).toBe(415);
    expect((await send('put', '/api/brand/favicon', staff)).status).toBe(403);
    const res = await picture('put', '/api/brand/favicon', PNG);
    expect([res.status, res.body.favicon?.name]).toEqual([200, 'favicon.png']);
    expect(files.has('favicon.ico')).toBe(false);
    expect((await request(bo.app).get('/api/brand/pictures/favicon.png').set('Cookie', owner)).type).toBe('image/png');

    // no logo any more: nor an icon made from it
    expect((await send('delete', '/api/brand/logo')).body.favicon).toBeUndefined();
    expect(files.has('favicon.png')).toBe(false);
    expect((await picture('put', '/api/brand/favicon', PNG)).status).toBe(409);
  });

  it('adds header pictures after the others, the single one first, each keeping the part of it in view', async () => {
    expect((await picture('post', '/api/brand/banners', SVG)).status).toBe(415);
    let res = await picture('post', '/api/brand/banners', PNG);
    expect(res.status).toBe(200);
    expect(res.body.banners).toMatchObject([{ name: 'banner-1.jpg', position: '40% 25%' }, { name: 'banner-2.png' }]);
    expect(res.body.banners[1].position).toBeUndefined();
    expect(files.has('banner.jpg')).toBe(false);
    expect(files.get('banner-1.jpg')).toEqual(JPEG);
    res = await picture('post', '/api/brand/banners', JPEG);
    await send('put', '/api/brand').send({ positions: { 'banner-3.jpg': '10% 90%' } });
    expect(tenant.brand.bannerPositions).toEqual(['40% 25%', '', '10% 90%']);

    // the second goes: the third's position follows it
    res = await send('delete', '/api/brand/banners/banner-2.png');
    expect(res.body.banners).toMatchObject([{ name: 'banner-1.jpg', position: '40% 25%' }, { name: 'banner-3.jpg', position: '10% 90%' }]);
    expect(tenant.brand.bannerPositions).toEqual(['40% 25%', '10% 90%']);

    // replaced by a PNG: banner-1.png, still first, still in view where it was
    res = await picture('put', '/api/brand/banners/banner-1.jpg', PNG);
    expect(res.body.banners).toMatchObject([{ name: 'banner-1.png', position: '40% 25%' }, { name: 'banner-3.jpg' }]);
    expect(files.has('banner-1.jpg')).toBe(false);
    expect((await send('delete', '/api/brand/banners/theme.css')).status).toBe(404);
  });

  it('has nine header pictures at most', async () => {
    for (let i = 1; i <= 9; i++) files.set(`banner-${i}.jpg`, JPEG);
    const res = await picture('post', '/api/brand/banners', JPEG);
    expect([res.status, res.body.detail]).toEqual([409, '9 header pictures at most: remove one first.']);
  });

  it('shows its pictures inert, and nothing else', async () => {
    const logo = await request(bo.app).get('/api/brand/pictures/logo.svg').set('Cookie', owner);
    expect([logo.status, logo.type]).toEqual([200, 'image/svg+xml']);
    expect(logo.headers['content-security-policy']).toContain('sandbox');
    expect((await request(bo.app).get('/api/brand/pictures/theme.css').set('Cookie', owner)).status).toBe(404);
    expect((await request(bo.app).get('/api/brand/pictures/messages.json').set('Cookie', owner)).status).toBe(404);
  });

  it('says so when the wording of the site cannot be read', async () => {
    files.set('messages.json', Buffer.from('{ broken'));
    const res = await send('put', '/api/brand').send({ texts: { fr: { 'home.title': 'x' } } });
    expect(res.status).toBe(409);
    expect(files.get('messages.json')!.toString()).toBe('{ broken');
  });
});
