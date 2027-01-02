import request from 'supertest';
import { afterAll, beforeAll, beforeEach, describe, expect, it } from 'vitest';
import { testConfig } from '@pta/portal-kit';
import { Stub } from '@pta/portal-kit/testing';
import { createApp } from '../src/app.ts';
import type { Config } from '../src/config.ts';

/** The operator's console against stubs of pta-tenant, pta-invoicing and Zitadel (its token and API). */
const PROJECT = '/management/v1/projects/p1';
const FABIEN = {
  id: 'fabien-gerard', name: 'Fabien Gérard', status: 'ACTIVE', currency: 'EUR',
  hosts: [{ host: 'fabien-gerard.localhost', portal: 'WWW' }], offerings: ['APPOINTMENTS', 'PASSES'],
  brand: { defaultLanguage: 'pt', languages: ['pt', 'en'] },
};
const FABIEN_ROLES = ['fabien-gerard:owner', 'fabien-gerard:staff', 'fabien-gerard:coach'];
const APPS = [
  { id: 'a1', name: 'pta-www', oidcConfig: { redirectUris: ['https://fabien-gerard.localhost/login'],
    postLogoutRedirectUris: ['https://fabien-gerard.localhost/'], devMode: false, clientId: 'c1', version: 'V1' } },
  { id: 'a2', name: 'pta-backoffice', oidcConfig: { redirectUris: [], postLogoutRedirectUris: [] } },
  { id: 'a3', name: 'pta-workspace', oidcConfig: {} },
];

let stub: Stub;
let app: ReturnType<typeof createApp>['app'];
let olga: string;
let dana: string;

beforeAll(async () => {
  stub = await Stub.start();
  const config: Config = {
    ...testConfig(stub.url),
    invoicingUrl: stub.url, customerUrl: stub.url, portalOrigin: 'https://{host}',
    zitadel: { clientId: 'pta-console-sa', clientSecret: 'test-only', projectId: 'p1' },
  };
  const created = createApp(config);
  app = created.app;
  olga = created.signIn.sessionCookie({ sub: 'olga', name: 'Olga' }, ['operator']);
  // a business's staff, not the platform's operator
  dana = created.signIn.sessionCookie({ sub: 'dana', preferred_username: 'dana' }, ['staff']);
});
afterAll(() => stub.close());
beforeEach(() => {
  stub.reset();
  stub.on('POST', '/oauth/v2/token', { json: { access_token: 't', expires_in: 3600 } });
  stub.on('POST', `${PROJECT}/apps/_search`, { json: { result: APPS } });
  stub.on('PUT', /^\/management\/v1\/projects\/p1\/apps\/a.\/oidc_config$/, { json: {} });
  stub.on('POST', '/management/v1/users/grants/_search', { json: { result: [] } });
});

const put = (path: string, body: unknown) =>
  request(app).put(path).set('Cookie', olga).set('X-PTA-Request', '1').send(body as object);

const post = (path: string, body: unknown = {}) =>
  request(app).post(path).set('Cookie', olga).set('X-PTA-Request', '1').send(body as object);
const remove = (path: string) => request(app).delete(path).set('Cookie', olga).set('X-PTA-Request', '1');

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
    stub.on('GET', '/tenants', { json: [FABIEN, { id: 'lucia-nunez', name: 'Lucia Núñez', currency: 'CHF' }] });
    stub.on('POST', `${PROJECT}/roles/_search`, { json: { result: [...FABIEN_ROLES, 'lucia-nunez:staff', 'operator'].map((key) => ({ key })) } });
    const res = await request(app).get('/api/businesses').set('Cookie', olga);
    expect(res.status).toBe(200);
    expect(res.body.map((b: any) => b.id)).toEqual(['fabien-gerard', 'lucia-nunez']);
    expect(res.body.map((b: any) => b.signIn)).toEqual([true, false]);
    expect(res.body[0].offerings).toEqual(['APPOINTMENTS', 'PASSES']);
    expect(res.body[1].status).toBe('ACTIVE');
    expect(stub.received('POST', '/oauth/v2/token')[0].headers.authorization)
      .toBe(`Basic ${Buffer.from('pta-console-sa:test-only').toString('base64')}`);
  });

  it('registers a new business, which gets its roles and its hosts at its portals', async () => {
    let registered = false;
    let roles: string[] = [];
    stub.on('GET', '/tenants/studio-nord', () => (registered
      ? { json: { id: 'studio-nord', name: 'Studio Nord', currency: 'CHF' } } : { status: 404 }));
    stub.on('PUT', '/tenants/studio-nord', () => {
      registered = true;
      return { json: { id: 'studio-nord', name: 'Studio Nord', status: 'ACTIVE', currency: 'CHF',
        hosts: [{ host: 'studio-nord.ch', portal: 'WWW' }, { host: 'office.studio-nord.ch', portal: 'BACKOFFICE' }] } };
    });
    stub.on('POST', `${PROJECT}/roles/_search`, () => ({ json: { result: roles.map((key) => ({ key })) } }));
    stub.on('POST', `${PROJECT}/roles/_bulk`, (r) => {
      roles = r.body.roles.map((x: { key: string }) => x.key);
      return { json: {} };
    });

    const res = await post('/api/businesses', {
      id: 'studio-nord', name: 'Studio Nord', currency: 'chf', offerings: ['GROUP_CLASSES'],
      hosts: [{ host: 'studio-nord.ch', portal: 'WWW' }, { host: 'office.studio-nord.ch', portal: 'BACKOFFICE' }],
    });
    expect(res.status).toBe(201);
    expect(res.body).toMatchObject({ id: 'studio-nord', signIn: true, people: [] });
    expect(stub.received('PUT', '/tenants/studio-nord')[0].body).toEqual({
      id: 'studio-nord', version: 0, name: 'Studio Nord', currency: 'CHF', offerings: ['GROUP_CLASSES'],
      hosts: [{ host: 'studio-nord.ch', portal: 'WWW' }, { host: 'office.studio-nord.ch', portal: 'BACKOFFICE' }],
    });
    expect(stub.received('POST', `${PROJECT}/roles/_bulk`)[0].body.roles).toEqual(
      ['owner', 'staff', 'coach'].map((r) => ({ key: `studio-nord:${r}`, displayName: `studio-nord:${r}`, group: 'studio-nord' })));
    // each portal's app comes back to its hosts too, its other settings as they were
    expect(stub.received('PUT', `${PROJECT}/apps/a1/oidc_config`)[0].body).toEqual({
      redirectUris: ['https://fabien-gerard.localhost/login', 'https://studio-nord.ch/login'],
      postLogoutRedirectUris: ['https://fabien-gerard.localhost/', 'https://studio-nord.ch/'], devMode: false,
    });
    expect(stub.received('PUT', `${PROJECT}/apps/a2/oidc_config`)[0].body).toEqual({
      redirectUris: ['https://office.studio-nord.ch/login'], postLogoutRedirectUris: ['https://office.studio-nord.ch/'],
    });
    expect(stub.received('PUT', `${PROJECT}/apps/a3/oidc_config`)).toHaveLength(0);
  });

  it('keeps the brand the console does not edit', async () => {
    stub.on('GET', '/tenants/fabien-gerard', { json: FABIEN });
    stub.on('PUT', '/tenants/fabien-gerard', { json: FABIEN });
    stub.on('POST', `${PROJECT}/roles/_search`, { json: { result: FABIEN_ROLES.map((key) => ({ key })) } });
    expect((await put('/api/businesses/fabien-gerard', { name: 'Fabien Gérard', status: 'SUSPENDED' })).status).toBe(200);
    const sent = stub.received('PUT', '/tenants/fabien-gerard')[0].body;
    expect(sent.status).toBe('SUSPENDED');
    expect(sent.brand.defaultLanguage).toBe('pt');
    // its sign-in was up to date: not changed
    expect(stub.received('POST', `${PROJECT}/roles/_bulk`)).toHaveLength(0);
    expect(stub.received('PUT', /oidc_config/)).toHaveLength(0);
  });

  it("keeps what the owner words while the operator saves", async () => {
    let tenant: any = { ...FABIEN, version: 1 };
    stub.on('GET', '/tenants/fabien-gerard', () => ({ json: tenant }));
    stub.on('POST', `${PROJECT}/roles/_search`, { json: { result: FABIEN_ROLES.map((key) => ({ key })) } });
    stub.on('PUT', '/tenants/fabien-gerard', (r) => {
      // its owner saves the brand between the operator's read and write
      if (tenant.version === 1) tenant = { ...tenant, version: 2, brand: { ...tenant.brand, tagline: { pt: 'Mexa-se' } } };
      if (r.body.version !== tenant.version) return { status: 412, json: { detail: 'changed meanwhile' } };
      tenant = { ...r.body, version: 3 };
      return { json: tenant };
    });
    expect((await put('/api/businesses/fabien-gerard', { name: 'Fabien Gérard', status: 'SUSPENDED' })).status).toBe(200);
    expect(tenant.status).toBe('SUSPENDED');
    expect(tenant.brand.tagline).toEqual({ pt: 'Mexa-se' });
    expect(stub.received('PUT', '/tenants/fabien-gerard')).toHaveLength(2);
  });

  it("puts the languages of a business's portals in its brand", async () => {
    stub.on('GET', '/tenants/fabien-gerard', { json: FABIEN });
    stub.on('PUT', '/tenants/fabien-gerard', { json: FABIEN });
    stub.on('POST', `${PROJECT}/roles/_search`, { json: { result: FABIEN_ROLES.map((key) => ({ key })) } });
    expect((await put('/api/businesses/fabien-gerard',
      { name: 'Fabien Gérard', languages: ['pt', 'en'], defaultLanguage: 'pt' })).status).toBe(200);
    expect(stub.received('PUT', '/tenants/fabien-gerard')[0].body.brand)
      .toMatchObject({ languages: ['pt', 'en'], defaultLanguage: 'pt' });
    expect((await put('/api/businesses/fabien-gerard', { name: 'Fabien Gérard', languages: ['pt', 'it'] })).status).toBe(400);
    expect((await put('/api/businesses/fabien-gerard',
      { name: 'Fabien Gérard', languages: ['pt'], defaultLanguage: 'fr' })).status).toBe(400);
  });

  it('tells its languages', async () => {
    const me = await request(app).get('/api/me').set('Cookie', olga);
    expect(me.status).toBe(200);
    expect(me.body).toEqual({ name: 'Olga', operator: true, languages: ['fr', 'en', 'de', 'es', 'pt'], defaultLanguage: 'en' });
  });

  it('never registers a business over another', async () => {
    stub.on('PUT', '/tenants/fabien-gerard', (r) => (r.body.version === 0 ? { status: 412, json: { detail: 'changed meanwhile' } } : { json: FABIEN }));
    const res = await post('/api/businesses', { id: 'fabien-gerard', name: 'Studio Nord' });
    expect(res.status).toBe(409);
    expect(res.body.code).toBe('SlugTaken');
    expect(stub.received('PUT', '/tenants/fabien-gerard')).toHaveLength(1);
    expect((await post('/api/businesses', { id: 'Not A Slug', name: 'X' })).body.code).toBe('SlugInvalid');
    expect((await post('/api/businesses', { name: 'X' })).body.code).toBe('SlugInvalid');
  });

  it('says which address is taken, in words the pages translate', async () => {
    stub.on('PUT', '/tenants/studio-nord', { status: 409, json: { detail: 'Already…', code: 'HostTaken', values: { hosts: 'a.ch (WWW)' } } });
    const res = await post('/api/businesses', { id: 'studio-nord', name: 'Studio Nord' });
    expect(res.status).toBe(409);
    expect(res.body).toMatchObject({ code: 'HostTaken', values: { hosts: 'a.ch (WWW)' } });
  });

  it('shows and saves the businesses while the sign-in service does not answer', async () => {
    stub.on('GET', '/tenants', { json: [FABIEN] });
    stub.on('GET', '/tenants/fabien-gerard', { json: FABIEN });
    stub.on('PUT', '/tenants/fabien-gerard', { json: FABIEN });
    stub.on('POST', `${PROJECT}/roles/_search`, { status: 503, json: {} });
    expect((await request(app).get('/api/businesses').set('Cookie', olga)).body[0]).toEqual(
      expect.not.objectContaining({ signIn: expect.anything() }));
    expect((await request(app).get('/api/businesses/fabien-gerard').set('Cookie', olga)).body).toEqual(
      expect.not.objectContaining({ signIn: expect.anything(), people: expect.anything() }));
    const saved = await put('/api/businesses/fabien-gerard', { name: 'Fabien Gérard' });
    expect(saved.status).toBe(200);
    expect(saved.body.signIn).toBe(false);
  });

  it('makes someone new an owner, with an account and an invitation in the language of the business', async () => {
    let grants: unknown[] = [];
    stub.on('GET', '/tenants/fabien-gerard', { json: FABIEN });
    stub.on('POST', `${PROJECT}/roles/_search`, { json: { result: FABIEN_ROLES.map((key) => ({ key })) } });
    stub.on('POST', '/v2/users', (r) => (r.body.queries[0].emailQuery ? { json: { result: [] } } : { json: { result: [
      { userId: 'u7', state: 'USER_STATE_ACTIVE', username: 'nina@example.ch',
        human: { profile: { givenName: 'Nina', familyName: 'Keller' }, email: { email: 'nina@example.ch' } } }] } }));
    stub.on('POST', '/v2/users/human', { json: { userId: 'u7' } });
    stub.on('POST', '/v2/users/u7/invite_code', { json: {} });
    stub.on('POST', '/management/v1/users/grants/_search', () => ({ json: { result: grants } }));
    stub.on('POST', '/management/v1/users/u7/grants', (r) => {
      grants = [{ id: 'g7', userId: 'u7', roleKeys: r.body.roleKeys }];
      return { json: { userGrantId: 'g7' } };
    });

    const res = await post('/api/businesses/fabien-gerard/owners', { email: 'Nina@Example.ch', firstName: 'Nina', lastName: 'Keller' });
    expect(res.status).toBe(201);
    expect(res.body.told).toBe(true);
    expect(res.body.business.people).toEqual([
      { id: 'u7', email: 'nina@example.ch', firstName: 'Nina', lastName: 'Keller', roles: ['owner'], pending: true }]);
    expect(stub.received('POST', '/v2/users/human')[0].body).toEqual({
      username: 'nina@example.ch', profile: { givenName: 'Nina', familyName: 'Keller', preferredLanguage: 'pt' },
      email: { email: 'nina@example.ch', returnCode: {} },
    });
    expect(stub.received('POST', '/v2/users/u7/invite_code')[0].body).toEqual({ sendCode: { applicationName: 'Operhythm',
      urlTemplate: `${stub.url}/ui/v2/login/verify?code={{.Code}}&userId={{.UserID}}&organization={{.OrgID}}&invite=true&business=fabien-gerard&portal=BACKOFFICE` } });
    expect(stub.received('POST', '/management/v1/users/u7/grants')[0].body).toEqual({ projectId: 'p1', roleKeys: ['fabien-gerard:owner'] });

    // again, once the mail leaves; and while it does not
    expect((await post('/api/businesses/fabien-gerard/owners/u7/invitation')).status).toBe(204);
    stub.on('POST', '/v2/users/u7/invite_code', { status: 500, json: {} });
    expect((await post('/api/businesses/fabien-gerard/owners/u7/invitation')).body.code).toBe('InvitationNotSent');
    grants = [];
    expect((await post('/api/businesses/fabien-gerard/owners', { email: 'nina@example.ch' })).body.told).toBe(false);
  });

  describe('the owners', () => {
    let roleKeys: string[];
    let others: object[];
    beforeEach(() => {
      roleKeys = ['lucia-nunez:staff', 'fabien-gerard:coach'];
      others = [];
      stub.on('GET', '/tenants/fabien-gerard', { json: FABIEN });
      stub.on('POST', `${PROJECT}/roles/_search`, { json: { result: FABIEN_ROLES.map((key) => ({ key })) } });
      stub.on('POST', '/v2/users', { json: { result: [{ userId: 'u3', human: { email: { email: 'dana@example.ch', isVerified: true } } }] } });
      stub.on('POST', '/management/v1/users/grants/_search', () => ({ json: { result: [{ id: 'g3', userId: 'u3', roleKeys }, ...others] } }));
      stub.on('PUT', '/management/v1/users/u3/grants/g3', (r) => {
        roleKeys = r.body.roleKeys;
        return { json: {} };
      });
    });

    it('keep what else they are, here and elsewhere, and their account', async () => {
      const made = await post('/api/businesses/fabien-gerard/owners', { email: 'dana@example.ch' });
      expect(made.status).toBe(201);
      expect(made.body.told).toBeUndefined();
      expect(roleKeys).toEqual(['lucia-nunez:staff', 'fabien-gerard:coach', 'fabien-gerard:owner']);
      expect(stub.received('POST', '/v2/users/human')).toHaveLength(0);
      expect((await post('/api/businesses/fabien-gerard/owners', { email: 'dana@example.ch' })).body.code).toBe('AlreadyOwner');
      expect((await post('/api/businesses/fabien-gerard/owners/u3/invitation')).body.code).toBe('NotWaiting');

      others = [{ id: 'g4', userId: 'u4', roleKeys: ['fabien-gerard:owner'] }];
      expect((await remove('/api/businesses/fabien-gerard/owners/u3')).status).toBe(200);
      expect(roleKeys).toEqual(['lucia-nunez:staff', 'fabien-gerard:coach']);
    });

    it('are one at least', async () => {
      roleKeys = ['fabien-gerard:owner'];
      const res = await remove('/api/businesses/fabien-gerard/owners/u3');
      expect(res.status).toBe(409);
      expect(res.body.code).toBe('LastOwner');
      expect(roleKeys).toEqual(['fabien-gerard:owner']);
    });

    it('are only those of this business', async () => {
      others = [{ id: 'g4', userId: 'u4', roleKeys: ['lucia-nunez:owner'] }];
      expect((await remove('/api/businesses/fabien-gerard/owners/u4')).body.code).toBe('NotAnOwner');
      expect((await remove('/api/businesses/fabien-gerard/owners/u3')).body.code).toBe('NotAnOwner');
      expect((await post('/api/businesses/fabien-gerard/owners/u4/invitation')).body.code).toBe('NotAnOwner');
    });

    it('are not someone whose address was never confirmed, nor an address which is none', async () => {
      stub.on('POST', '/v2/users', { json: { result: [{ userId: 'u3', human: { email: { email: 'eve@example.ch' } } }] } });
      stub.on('GET', '/v2/users/u3/authentication_methods', { json: { authMethodTypes: ['AUTHENTICATION_METHOD_TYPE_PASSWORD'] } });
      expect((await post('/api/businesses/fabien-gerard/owners', { email: 'eve@example.ch' })).body.code).toBe('AccountUnconfirmed');
      expect((await post('/api/businesses/fabien-gerard/owners', { email: 'eve' })).body.code).toBe('InvalidAddress');
      expect(roleKeys).toEqual(['lucia-nunez:staff', 'fabien-gerard:coach']);
    });
  });

  it('takes only slugs', async () => {
    expect((await put('/api/businesses/Not%20A%20Slug', { name: 'X' })).status).toBe(400);
  });

  it('refuses a change without the request header', async () => {
    const res = await request(app).put('/api/businesses/x').set('Cookie', olga).send({ name: 'X' });
    expect(res.status).toBe(403);
    expect(res.body.detail).toBe('Missing X-PTA-Request header.');
  });

  it("lists a business's brand files, shows one inert, adds, replaces and removes them", async () => {
    stub.on('GET', '/tenants/lucia-nunez/assets', { json: [
      { name: 'theme.css', contentType: 'text/css; charset=utf-8', size: 120 },
      { name: 'logo.png', contentType: 'image/png', size: 13045, width: 512, height: 512 }] });
    const list = await request(app).get('/api/businesses/lucia-nunez/files').set('Cookie', olga);
    expect(list.status).toBe(200);
    expect(list.body.map((f: { name: string }) => f.name)).toEqual(['logo.png', 'theme.css']);

    stub.on('GET', '/tenants/lucia-nunez/assets/logo.svg', { body: '<svg xmlns="http://www.w3.org/2000/svg"/>', type: 'image/svg+xml' });
    const shown = await request(app).get('/api/businesses/lucia-nunez/files/logo.svg').set('Cookie', olga);
    expect(shown.status).toBe(200);
    expect(shown.headers['content-type']).toContain('image/svg+xml');
    expect(shown.headers['content-security-policy']).toContain('sandbox');

    stub.on('PUT', '/tenants/lucia-nunez/assets/banner-1.jpg', (r) => ({ json: { name: 'banner-1.jpg', contentType: 'image/jpeg', size: r.raw.length } }));
    const jpeg = Buffer.from([0xff, 0xd8, 0xff, 0xe0, 1, 2, 3]);
    const added = await request(app).put('/api/businesses/lucia-nunez/files/banner-1.jpg').set('Cookie', olga)
      .set('X-PTA-Request', '1').set('Content-Type', 'application/octet-stream').send(jpeg);
    expect(added.status).toBe(200);
    expect(added.body).toMatchObject({ name: 'banner-1.jpg', size: 7 });
    const sent = stub.received('PUT', '/tenants/lucia-nunez/assets/banner-1.jpg')[0];
    expect(sent.headers['content-type']).toBe('image/jpeg');
    expect(sent.raw.equals(jpeg)).toBe(true);

    stub.on('DELETE', '/tenants/lucia-nunez/assets/banner-1.jpg', { status: 204 });
    const removed = await request(app).delete('/api/businesses/lucia-nunez/files/banner-1.jpg').set('Cookie', olga).set('X-PTA-Request', '1');
    expect(removed.status).toBe(204);
  });

  it('takes only brand files named as the portals look for them, and not empty', async () => {
    const send = (name: string, body: Buffer) => request(app).put(`/api/businesses/lucia-nunez/files/${name}`)
      .set('Cookie', olga).set('X-PTA-Request', '1').set('Content-Type', 'application/octet-stream').send(body);
    expect((await send('Logo.PNG', Buffer.from('x'))).status).toBe(400);
    expect((await send('script.js', Buffer.from('x'))).status).toBe(400);
    expect((await send('logo.png', Buffer.alloc(0))).status).toBe(400);
    expect(stub.received('PUT', /assets/)).toHaveLength(0);
    // without the request header, nothing changes
    const res = await request(app).delete('/api/businesses/lucia-nunez/files/logo.png').set('Cookie', olga);
    expect(res.status).toBe(403);
  });

  it('gives the fees of the businesses with their names', async () => {
    stub.on('GET', '/platform/fees', { json: { from: '2026-12-01', to: '2026-12-04', businesses: [
      { business: 'lucia-nunez', currency: 'chf', payments: 2, amount: 25000, fees: 1250, refunded: 10000, feesBack: 500 }] } });
    stub.on('GET', '/tenants', { json: [{ id: 'lucia-nunez', name: 'Lucia Núñez' }] });
    const res = await request(app).get('/api/fees?from=2026-12-01').set('Cookie', olga);
    expect(res.status).toBe(200);
    expect(res.body.businesses[0]).toMatchObject({ name: 'Lucia Núñez', netFees: 750 });
    expect(stub.received('GET', '/platform/fees')[0].query.get('from')).toBe('2026-12-01');
    expect((await request(app).get('/api/fees?from=2026-12-02&to=2026-12-01').set('Cookie', olga)).body.code).toBe('PeriodInvalid');
  });

  it('serves the SPA behind sign-in', async () => {
    const issuer = stub.url;
    stub.on('GET', '/.well-known/openid-configuration', { json: {
      issuer, authorization_endpoint: `${issuer}/oauth/v2/authorize`, token_endpoint: `${issuer}/oauth/v2/token`,
      jwks_uri: `${issuer}/oauth/v2/keys`, response_types_supported: ['code'] } });
    const page = await request(app).get('/businesses');
    expect(page.status).toBe(302);
    expect(page.headers.location).toMatch(/\/oauth\/v2\/authorize\?/);
  });
});

describe('someone who lost their phone', () => {
  const grant = (...roleKeys: string[]) => stub.on('POST', '/management/v1/users/grants/_search', { json: { result: [{ id: 'g1', userId: 'u1', roleKeys }] } });
  const reset = (cookie = olga) => request(app).delete('/api/businesses/fabien-gerard/people/u1/second-factor').set('Cookie', cookie).set('X-PTA-Request', '1');
  beforeEach(() => {
    stub.on('POST', '/v2/users/u1/authentication_factors/_search', { json: { result: [{ otp: {} }] } });
    stub.on('DELETE', '/v2/users/u1/totp', { json: {} });
    stub.on('POST', '/v2/users', { json: { result: [{ userId: 'u1', human: { profile: { preferredLanguage: 'pt' }, email: { email: 'f@example.ch' } } }] } });
    stub.on('POST', '/second-factor-removals', { status: 204 });
  });

  it('is let in again by the operator, and told by the business, in their language', async () => {
    grant('fabien-gerard:owner', 'lucia-nunez:coach');
    const res = await reset();
    expect([res.status, res.body]).toEqual([200, { told: true }]);
    expect(stub.received('DELETE', '/v2/users/u1/totp')).toHaveLength(1);
    expect(stub.received('POST', '/second-factor-removals').map((r) => [r.headers['x-pta-tenant'], r.body])).toEqual([['fabien-gerard', { address: 'f@example.ch', language: 'pt' }]]);
  });

  it('works for that business, and it is the operator who asks', async () => {
    grant('lucia-nunez:owner');
    expect((await reset()).body.code).toBe('NotInBusiness');
    grant('fabien-gerard:owner');
    expect((await reset(dana)).status).toBe(403);
    expect(stub.received('DELETE', /./)).toHaveLength(0);
  });
});
