import request from 'supertest';
import { afterAll, beforeAll, beforeEach, describe, expect, it } from 'vitest';
import { workspace, type Workspace } from './setup.ts';

const LUISA = 'luisa-castaneda.localhost';

/** Who may use the coach workspace: signed-in coaches only. */
describe('access', () => {
  let ws: Workspace;
  beforeAll(async () => { ws = await workspace(); });
  afterAll(() => ws.stub.close());
  beforeEach(() => ws.stub.reset());

  it('asks anonymous visitors to sign in', async () => {
    expect((await request(ws.app).get('/api/me')).status).toBe(401);
    expect((await request(ws.app).get('/api/agenda')).status).toBe(401);
  });

  it('tells the signed-in who are not coaches, and refuses them', async () => {
    const alice = ws.as('alice');
    const me = await request(ws.app).get('/api/me').set('Cookie', alice);
    expect(me.status).toBe(200);
    expect(me.body).toMatchObject({ coach: false, business: { id: 'luisa-castaneda' },
      // a business unknown to pta-tenant in the tests: the workspace's own languages
      languages: ['fr', 'en', 'de', 'es', 'pt'], defaultLanguage: 'en' });
    expect(me.body.instructor).toBeUndefined();
    expect((await request(ws.app).get('/api/agenda').set('Cookie', alice)).status).toBe(403);
  });

  it('takes staff for no coach', async () => {
    expect((await request(ws.app).get('/api/agenda').set('Cookie', ws.as('dana', { 'luisa-castaneda': ['staff'] }))).status).toBe(403);
  });
});

/** One coach workspace for every business: the host it is reached at names the business, as pta-tenant registers it. */
describe('the business of the host', () => {
  let ws: Workspace;
  beforeAll(async () => { ws = await workspace(''); });
  afterAll(() => ws.stub.close());
  beforeEach(() => {
    ws.stub.reset();
    ws.resolver.forget();
    ws.stub.on('GET', `/tenants/by-host/${LUISA}`, { json: { id: 'luisa-castaneda', name: 'Luisa Castañeda', status: 'ACTIVE',
      currency: 'CHF', offerings: ['GROUP_CLASSES'], brand: { defaultLanguage: 'fr', languages: ['fr'] } } }, { portal: 'WORKSPACE' });
    ws.stub.on('GET', '/tenants/luisa-castaneda/assets', { json: [] });
  });

  it("is the workspace of the host's business", async () => {
    const me = await request(ws.app).get('/api/me').set('Host', `${LUISA}:8087`).set('Cookie', ws.as('alice'));
    expect(me.status).toBe(200);
    expect(me.body.business).toMatchObject({ id: 'luisa-castaneda', name: 'Luisa Castañeda' });
  });

  it('has no workspace at a host no business answers at', async () => {
    expect((await request(ws.app).get('/api/me').set('Host', 'nobody.example').set('Cookie', ws.as('alice'))).status).toBe(404);
  });
});

/** The header's brand files, as on the business's sign-in pages: its own, from pta-tenant. */
describe('the brand files', () => {
  let ws: Workspace;
  beforeAll(async () => { ws = await workspace(); });
  afterAll(() => ws.stub.close());
  beforeEach(() => {
    ws.stub.reset();
    ws.stub.on('GET', '/tenants/luisa-castaneda', { json: { id: 'luisa-castaneda', name: 'Someone', currency: 'CHF' } });
    ws.stub.on('GET', '/tenants/luisa-castaneda/assets', { json: [
      { name: 'logo.png', contentType: 'image/png', size: 3 }, { name: 'banner-1.jpg', contentType: 'image/jpeg', size: 3 },
      { name: 'theme.css', contentType: 'text/css', size: 10 }] });
    ws.stub.on('GET', '/tenants/luisa-castaneda/assets/logo.png', { body: Buffer.from([1, 2, 3]), type: 'application/octet-stream' });
    ws.stub.on('GET', '/tenants/luisa-castaneda/assets/banner-1.jpg', { body: Buffer.from([4, 5, 6]), type: 'application/octet-stream' });
    ws.stub.on('GET', '/tenants/luisa-castaneda/assets/theme.css', { body: ':root { }', type: 'application/octet-stream' });
  });

  it("serves the business's logo, picture and colours", async () => {
    const someone = ws.as('someone');
    expect((await request(ws.app).get('/brand/logo').set('Cookie', someone)).type).toBe('image/png');
    expect((await request(ws.app).get('/brand/banner').set('Cookie', someone)).type).toBe('image/jpeg');
    const theme = await request(ws.app).get('/brand/theme.css').set('Cookie', someone);
    expect([theme.status, theme.type, theme.text]).toEqual([200, 'text/css', ':root { }']);
  });

  it('serves nothing else', async () => {
    const someone = ws.as('someone');
    expect((await request(ws.app).get('/brand/favicon.png').set('Cookie', someone)).status).toBe(404);
    ws.stub.on('GET', '/tenants/luisa-castaneda/assets', { json: [] });
    expect((await request(ws.app).get('/brand/logo').set('Cookie', someone)).status).toBe(404);
  });
});
