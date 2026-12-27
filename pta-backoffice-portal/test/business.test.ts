import request from 'supertest';
import { afterAll, beforeAll, beforeEach, describe, expect, it } from 'vitest';
import { backOffice } from './setup.ts';

const LUISA = 'luisa-castaneda.localhost';
const STAFF = { 'luisa-castaneda': ['staff'], 'closed-studio': ['staff'] };

/** One back office for every business: the host it is reached at names the business, as pta-tenant registers it. */
describe('the business of the host', () => {
  let bo: Awaited<ReturnType<typeof backOffice>>;
  beforeAll(async () => { bo = await backOffice(''); });
  afterAll(() => bo.stub.close());
  beforeEach(() => {
    bo.stub.reset();
    bo.resolver.forget();
    bo.stub.on('GET', `/tenants/by-host/${LUISA}`, { json: {
      id: 'luisa-castaneda', name: 'Luisa Castañeda', status: 'ACTIVE', currency: 'CHF', offerings: ['GROUP_CLASSES'],
      brand: { defaultLanguage: 'fr', languages: ['fr'] } } }, { portal: 'BACKOFFICE' });
    bo.stub.on('GET', '/tenants/luisa-castaneda/assets', { json: [] });
    bo.stub.on('GET', '/tenants/by-host/closed-studio.localhost', { json: {
      id: 'closed-studio', name: 'Closed Studio', status: 'SUSPENDED', currency: 'CHF' } });
    bo.stub.on('GET', '/tenants/closed-studio/assets', { json: [] });
  });

  it('closes a suspended business', async () => {
    const res = await request(bo.app).get('/api/me').set('Host', 'closed-studio.localhost').set('Cookie', bo.as('dana', STAFF));
    expect(res.status).toBe(503);
    expect(res.body).toMatchObject({ code: 'BusinessSuspended', detail: 'Closed Studio is closed for the moment.' });
  });

  it("is the back office of the host's business", async () => {
    const res = await request(bo.app).get('/api/me').set('Host', `${LUISA}:8085`).set('Cookie', bo.as('dana', STAFF));
    expect(res.status).toBe(200);
    // the business's own languages (its brand): French only
    expect(res.body).toMatchObject({
      business: { id: 'luisa-castaneda', name: 'Luisa Castañeda', currency: 'CHF' }, languages: ['fr'], defaultLanguage: 'fr',
    });
  });

  it("asks the services for the host's business", async () => {
    bo.stub.on('GET', '/articles', { json: [] });
    expect((await request(bo.app).get('/api/articles').set('Host', LUISA).set('Cookie', bo.as('dana', STAFF))).status).toBe(200);
    expect(bo.stub.received('GET', '/articles')[0].headers['x-pta-tenant']).toBe('luisa-castaneda');
  });

  it('has no back office at a host no business answers at', async () => {
    expect((await request(bo.app).get('/api/me').set('Host', 'nobody.example').set('Cookie', bo.as('dana', STAFF))).status).toBe(404);
  });
});

/** The header's brand files, as on the business's sign-in pages: its own, from pta-tenant. */
describe('the brand files', () => {
  let bo: Awaited<ReturnType<typeof backOffice>>;
  beforeAll(async () => { bo = await backOffice(); });
  afterAll(() => bo.stub.close());
  beforeEach(() => {
    bo.stub.reset();
    bo.stub.on('GET', '/tenants/francois-marques', { json: { id: 'francois-marques', name: 'Someone', currency: 'CHF' } });
    bo.stub.on('GET', '/tenants/francois-marques/assets', { json: [
      { name: 'logo.png', contentType: 'image/png', size: 3 }, { name: 'banner-1.jpg', contentType: 'image/jpeg', size: 3 },
      { name: 'favicon.png', contentType: 'image/png', size: 3 }, { name: 'theme.css', contentType: 'text/css', size: 10 }] });
    bo.stub.on('GET', '/tenants/francois-marques/assets/favicon.png', { body: Buffer.from([7, 8, 9]), type: 'application/octet-stream' });
    bo.stub.on('GET', '/tenants/francois-marques/assets/logo.png', { body: Buffer.from([1, 2, 3]), type: 'application/octet-stream' });
    bo.stub.on('GET', '/tenants/francois-marques/assets/banner-1.jpg', { body: Buffer.from([4, 5, 6]), type: 'application/octet-stream' });
    bo.stub.on('GET', '/tenants/francois-marques/assets/theme.css', { body: ':root { }', type: 'application/octet-stream' });
  });

  it("serves the business's logo, picture and colours", async () => {
    const someone = bo.as('someone');
    const logo = await request(bo.app).get('/brand/logo').set('Cookie', someone);
    expect([logo.status, logo.type]).toEqual([200, 'image/png']);
    const banner = await request(bo.app).get('/brand/banner').set('Cookie', someone);
    expect([banner.status, banner.type]).toEqual([200, 'image/jpeg']);
    const icon = await request(bo.app).get('/brand/favicon').set('Cookie', someone);
    expect([icon.status, icon.type]).toEqual([200, 'image/png']);
    const theme = await request(bo.app).get('/brand/theme.css').set('Cookie', someone);
    expect([theme.status, theme.type, theme.text]).toEqual([200, 'text/css', ':root { }']);
  });

  it('serves nothing else', async () => {
    const someone = bo.as('someone');
    expect((await request(bo.app).get('/brand/favicon.png').set('Cookie', someone)).status).toBe(404);
    // a business without a logo: its initials
    bo.stub.on('GET', '/tenants/francois-marques/assets', { json: [] });
    expect((await request(bo.app).get('/brand/logo').set('Cookie', someone)).status).toBe(404);
  });
});
