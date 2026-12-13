import request from 'supertest';
import { afterAll, beforeAll, beforeEach, describe, expect, it } from 'vitest';
import { testConfig } from '@pta/portal-kit';
import { Stub } from '@pta/portal-kit/testing';
import { createApp } from '../src/app.ts';
import type { Config } from '../src/config.ts';

/** The operator's console against stubs of pta-tenant, pta-invoicing and Keycloak (its token and admin API). */
const ADMIN = '/admin/realms/pta';
const FRANCOIS = {
  id: 'francois-marques', name: 'François Marques', status: 'ACTIVE', currency: 'EUR',
  hosts: [{ host: 'francois-marques.localhost', portal: 'WWW' }], offerings: ['APPOINTMENTS', 'PASSES'],
  brand: { defaultLanguage: 'pt', languages: ['pt', 'en'] },
};
const FRANCOIS_ORG = [{
  id: 'o1', name: 'François Marques', alias: 'francois-marques', domains: [{ name: 'francois-marques.localhost' }],
  attributes: { ptaSite: ['https://francois-marques.localhost'], ptaLanguages: ['pt', 'en'] },
}];

let stub: Stub;
let app: ReturnType<typeof createApp>['app'];
let olga: string;
let dana: string;

beforeAll(async () => {
  stub = await Stub.start();
  const config: Config = {
    ...testConfig(stub.url, { clientId: 'pta-console' }),
    invoicingUrl: stub.url, customerSite: 'https://{host}',
  };
  const created = createApp(config);
  app = created.app;
  olga = created.signIn.sessionCookie({ sub: 'olga', name: 'Olga' }, ['operator']);
  dana = created.signIn.sessionCookie({ sub: 'dana', preferred_username: 'dana' }, ['staff']);
});
afterAll(() => stub.close());
beforeEach(() => {
  stub.reset();
  stub.on('POST', '/realms/pta/protocol/openid-connect/token', { json: { access_token: 't' } });
});

const put = (path: string, body: unknown) =>
  request(app).put(path).set('Cookie', olga).set('X-PTA-Request', '1').send(body as object);

describe('the console', () => {
  it('lets only the signed-in in', async () => {
    expect((await request(app).get('/api/me')).status).toBe(401);
  });

  it("does not take a business's staff for the operator", async () => {
    const me = await request(app).get('/api/me').set('Cookie', dana);
    expect(me.status).toBe(200);
    expect(me.body.operator).toBe(false);
    expect((await request(app).get('/api/businesses').set('Cookie', dana)).status).toBe(403);
  });

  it('lists the businesses with whether their sign-in exists', async () => {
    stub.on('GET', '/tenants', { json: [FRANCOIS, { id: 'luisa-castaneda', name: 'Luisa Castañeda', currency: 'CHF' }] });
    stub.on('GET', `${ADMIN}/organizations`, { json: [{ id: 'o1', name: 'François Marques', alias: 'francois-marques' }] });
    const res = await request(app).get('/api/businesses').set('Cookie', olga);
    expect(res.status).toBe(200);
    expect(res.body.map((b: any) => b.id)).toEqual(['francois-marques', 'luisa-castaneda']);
    expect(res.body.map((b: any) => b.signIn)).toEqual([true, false]);
    expect(res.body[0].offerings).toEqual(['APPOINTMENTS', 'PASSES']);
    expect(res.body[1].status).toBe('ACTIVE');
  });

  it('registers a new business, which gets its sign-in', async () => {
    let registered = false;
    let created = false;
    stub.on('GET', '/tenants/studio-nord', () => (registered
      ? { json: { id: 'studio-nord', name: 'Studio Nord', currency: 'CHF' } } : { status: 404 }));
    stub.on('PUT', '/tenants/studio-nord', () => {
      registered = true;
      return { json: { id: 'studio-nord', name: 'Studio Nord', status: 'ACTIVE', currency: 'CHF',
        hosts: [{ host: 'studio-nord.ch', portal: 'WWW' }, { host: 'office.studio-nord.ch', portal: 'BACKOFFICE' }] } };
    });
    stub.on('GET', `${ADMIN}/organizations`, () => ({
      json: created ? [{ id: 'o9', name: 'Studio Nord', alias: 'studio-nord' }] : [] }));
    stub.on('GET', `${ADMIN}/organizations/o9/groups`, { json: [] });
    stub.on('POST', `${ADMIN}/organizations/o9/groups`, { status: 201 });
    stub.on('GET', `${ADMIN}/organizations/o9/members`, { json: [] });
    locationOf(`${ADMIN}/organizations`, `http://kc${ADMIN}/organizations/o9`, () => {
      created = true;
    });

    const res = await put('/api/businesses/studio-nord', {
      name: 'Studio Nord', currency: 'chf', offerings: ['GROUP_CLASSES'],
      hosts: [{ host: 'studio-nord.ch', portal: 'WWW' }, { host: 'office.studio-nord.ch', portal: 'BACKOFFICE' }],
    });
    expect(res.status).toBe(200);
    expect(res.body).toMatchObject({ id: 'studio-nord', signIn: true });
    expect(stub.received('PUT', '/tenants/studio-nord')[0].body).toEqual({
      id: 'studio-nord', name: 'Studio Nord', currency: 'CHF', offerings: ['GROUP_CLASSES'],
      hosts: [{ host: 'studio-nord.ch', portal: 'WWW' }, { host: 'office.studio-nord.ch', portal: 'BACKOFFICE' }],
    });
    expect(stub.received('POST', `${ADMIN}/organizations`)[0].body).toEqual({
      name: 'Studio Nord', alias: 'studio-nord', enabled: true, description: 'The business studio-nord',
      domains: [{ name: 'studio-nord.ch' }, { name: 'office.studio-nord.ch' }],
      attributes: { ptaSite: ['https://studio-nord.ch'] },
    });
    expect(stub.received('POST', `${ADMIN}/organizations/o9/groups`).map((r) => r.body.name)).toEqual(['owner', 'staff', 'coach']);
  });

  it('keeps the brand the console does not edit', async () => {
    stub.on('GET', '/tenants/francois-marques', { json: FRANCOIS });
    stub.on('PUT', '/tenants/francois-marques', { json: FRANCOIS });
    stub.on('GET', `${ADMIN}/organizations`, { json: FRANCOIS_ORG });
    stub.on('GET', /^\/admin\/realms\/pta\/organizations\/o1\/(groups|members)$/, { json: [] });
    stub.on('POST', `${ADMIN}/organizations/o1/groups`, { status: 201 });
    expect((await put('/api/businesses/francois-marques', { name: 'François Marques', status: 'SUSPENDED' })).status).toBe(200);
    const sent = stub.received('PUT', '/tenants/francois-marques')[0].body;
    expect(sent.status).toBe('SUSPENDED');
    expect(sent.brand.defaultLanguage).toBe('pt');
    // the organization was up to date: not changed
    expect(stub.received('PUT', `${ADMIN}/organizations/o1`)).toHaveLength(0);
  });

  it("puts the languages of a business's portals in its brand", async () => {
    stub.on('GET', '/tenants/francois-marques', { json: FRANCOIS });
    stub.on('PUT', '/tenants/francois-marques', { json: FRANCOIS });
    stub.on('GET', `${ADMIN}/organizations`, { json: FRANCOIS_ORG });
    stub.on('GET', /^\/admin\/realms\/pta\/organizations\/o1\/(groups|members)$/, { json: [] });
    stub.on('POST', `${ADMIN}/organizations/o1/groups`, { status: 201 });
    expect((await put('/api/businesses/francois-marques',
      { name: 'François Marques', languages: ['pt', 'en'], defaultLanguage: 'pt' })).status).toBe(200);
    expect(stub.received('PUT', '/tenants/francois-marques')[0].body.brand)
      .toMatchObject({ languages: ['pt', 'en'], defaultLanguage: 'pt' });
    expect((await put('/api/businesses/francois-marques', { name: 'François Marques', languages: ['pt', 'it'] })).status).toBe(400);
    expect((await put('/api/businesses/francois-marques',
      { name: 'François Marques', languages: ['pt'], defaultLanguage: 'fr' })).status).toBe(400);
  });

  it('tells its languages', async () => {
    const me = await request(app).get('/api/me').set('Cookie', olga);
    expect(me.status).toBe(200);
    expect(me.body).toEqual({ name: 'Olga', operator: true, languages: ['fr', 'en', 'de', 'es', 'pt'], defaultLanguage: 'en' });
  });

  it('gives someone new an account, an invitation and their roles', async () => {
    let member = false;
    stub.on('GET', '/tenants/francois-marques', { json: FRANCOIS });
    stub.on('GET', `${ADMIN}/organizations`, { json: FRANCOIS_ORG });
    stub.on('GET', `${ADMIN}/organizations/o1/groups`, {
      json: [{ id: 'g1', name: 'owner' }, { id: 'g2', name: 'staff' }, { id: 'g3', name: 'coach' }] });
    stub.on('GET', `${ADMIN}/users`, { json: [] });
    locationOf(`${ADMIN}/users`, `http://kc${ADMIN}/users/u7`);
    stub.on('PUT', `${ADMIN}/users/u7/execute-actions-email`, { status: 204 });
    stub.on('GET', `${ADMIN}/organizations/o1/members`, () => ({
      json: member ? [{ id: 'u7', email: 'nina@example.ch', firstName: 'Nina', emailVerified: false }] : [] }));
    stub.on('POST', `${ADMIN}/organizations/o1/members`, () => {
      member = true;
      return { status: 201 };
    });
    stub.on('PUT', /^\/admin\/realms\/pta\/organizations\/o1\/groups\/g.\/members\/u7$/, { status: 204 });
    stub.on('DELETE', /^\/admin\/realms\/pta\/organizations\/o1\/groups\/g.\/members\/u7$/, { status: 404 });
    stub.on('GET', /^\/admin\/realms\/pta\/organizations\/o1\/groups\/g[12]\/members$/, { json: [] });
    stub.on('GET', `${ADMIN}/organizations/o1/groups/g3/members`, { json: [{ id: 'u7' }] });

    const res = await put('/api/businesses/francois-marques/people',
      { email: 'Nina@Example.ch', firstName: 'Nina', lastName: 'Keller', roles: ['coach'] });
    expect(res.status).toBe(200);
    expect(res.body.people.map((p: any) => p.email)).toEqual(['nina@example.ch']);
    expect(res.body.people[0]).toMatchObject({ roles: ['coach'], pending: true });
    expect(stub.received('POST', `${ADMIN}/users`)[0].body).toEqual({
      username: 'nina@example.ch', email: 'nina@example.ch', firstName: 'Nina', lastName: 'Keller', enabled: true,
      emailVerified: false, requiredActions: ['VERIFY_EMAIL', 'UPDATE_PASSWORD'],
    });
    expect(stub.received('PUT', `${ADMIN}/users/u7/execute-actions-email`)).toHaveLength(1);
    expect(stub.received('POST', `${ADMIN}/organizations/o1/members`)[0].raw.toString()).toContain('u7');
    expect(stub.received('PUT', `${ADMIN}/organizations/o1/groups/g3/members/u7`)).toHaveLength(1);
    expect(stub.received('PUT', `${ADMIN}/organizations/o1/groups/g1/members/u7`)).toHaveLength(0);
  });

  it("takes only a business's roles, and slugs", async () => {
    expect((await put('/api/businesses/francois-marques/people', { email: 'nina@example.ch', roles: ['admin'] })).status).toBe(400);
    expect((await put('/api/businesses/Not%20A%20Slug', { name: 'X' })).status).toBe(400);
  });

  it('refuses a change without the request header', async () => {
    const res = await request(app).put('/api/businesses/x').set('Cookie', olga).send({ name: 'X' });
    expect(res.status).toBe(403);
    expect(res.body.detail).toBe('Missing X-PTA-Request header.');
  });

  it("lists a business's brand files, shows one inert, adds, replaces and removes them", async () => {
    stub.on('GET', '/tenants/luisa-castaneda/assets', { json: [
      { name: 'theme.css', contentType: 'text/css; charset=utf-8', size: 120 },
      { name: 'logo.png', contentType: 'image/png', size: 13045, width: 512, height: 512 }] });
    const list = await request(app).get('/api/businesses/luisa-castaneda/files').set('Cookie', olga);
    expect(list.status).toBe(200);
    expect(list.body.map((f: { name: string }) => f.name)).toEqual(['logo.png', 'theme.css']);

    stub.on('GET', '/tenants/luisa-castaneda/assets/logo.svg', { body: '<svg xmlns="http://www.w3.org/2000/svg"/>', type: 'image/svg+xml' });
    const shown = await request(app).get('/api/businesses/luisa-castaneda/files/logo.svg').set('Cookie', olga);
    expect(shown.status).toBe(200);
    expect(shown.headers['content-type']).toContain('image/svg+xml');
    expect(shown.headers['content-security-policy']).toContain('sandbox');

    stub.on('PUT', '/tenants/luisa-castaneda/assets/banner-1.jpg', (r) => ({ json: { name: 'banner-1.jpg', contentType: 'image/jpeg', size: r.raw.length } }));
    const jpeg = Buffer.from([0xff, 0xd8, 0xff, 0xe0, 1, 2, 3]);
    const added = await request(app).put('/api/businesses/luisa-castaneda/files/banner-1.jpg').set('Cookie', olga)
      .set('X-PTA-Request', '1').set('Content-Type', 'application/octet-stream').send(jpeg);
    expect(added.status).toBe(200);
    expect(added.body).toMatchObject({ name: 'banner-1.jpg', size: 7 });
    const sent = stub.received('PUT', '/tenants/luisa-castaneda/assets/banner-1.jpg')[0];
    expect(sent.headers['content-type']).toBe('image/jpeg');
    expect(sent.raw.equals(jpeg)).toBe(true);

    stub.on('DELETE', '/tenants/luisa-castaneda/assets/banner-1.jpg', { status: 204 });
    const removed = await request(app).delete('/api/businesses/luisa-castaneda/files/banner-1.jpg').set('Cookie', olga).set('X-PTA-Request', '1');
    expect(removed.status).toBe(204);
  });

  it('takes only brand files named as the portals look for them, and not empty', async () => {
    const send = (name: string, body: Buffer) => request(app).put(`/api/businesses/luisa-castaneda/files/${name}`)
      .set('Cookie', olga).set('X-PTA-Request', '1').set('Content-Type', 'application/octet-stream').send(body);
    expect((await send('Logo.PNG', Buffer.from('x'))).status).toBe(400);
    expect((await send('script.js', Buffer.from('x'))).status).toBe(400);
    expect((await send('logo.png', Buffer.alloc(0))).status).toBe(400);
    expect(stub.received('PUT', /assets/)).toHaveLength(0);
    // without the request header, nothing changes
    const res = await request(app).delete('/api/businesses/luisa-castaneda/files/logo.png').set('Cookie', olga);
    expect(res.status).toBe(403);
  });

  it('gives the fees of the businesses with their names', async () => {
    stub.on('GET', '/platform/fees', { json: { from: '2026-12-01', to: '2026-12-04', businesses: [
      { business: 'luisa-castaneda', currency: 'chf', payments: 2, amount: 25000, fees: 1250, refunded: 10000, feesBack: 500 }] } });
    stub.on('GET', '/tenants', { json: [{ id: 'luisa-castaneda', name: 'Luisa Castañeda' }] });
    const res = await request(app).get('/api/fees?from=2026-12-01').set('Cookie', olga);
    expect(res.status).toBe(200);
    expect(res.body.businesses[0]).toMatchObject({ name: 'Luisa Castañeda', netFees: 750 });
    expect(stub.received('GET', '/platform/fees')[0].query.get('from')).toBe('2026-12-01');
  });

  it('serves the SPA behind sign-in', async () => {
    const issuer = `${stub.url}/realms/pta`;
    stub.on('GET', '/realms/pta/.well-known/openid-configuration', { json: {
      issuer, authorization_endpoint: `${issuer}/protocol/openid-connect/auth`, token_endpoint: `${issuer}/protocol/openid-connect/token`,
      jwks_uri: `${issuer}/protocol/openid-connect/certs`, response_types_supported: ['code'] } });
    const page = await request(app).get('/businesses');
    expect(page.status).toBe(302);
    expect(page.headers.location).toMatch(/\/realms\/pta\/protocol\/openid-connect\/auth\?/);
  });
});

/** A stubbed creation answering 201 with the created resource's Location. */
function locationOf(path: string, location: string, then?: () => void) {
  stub.on('POST', path, () => {
    then?.();
    return { status: 201, headers: { Location: location } };
  });
}
