import express from 'express';
import request from 'supertest';
import { afterAll, afterEach, beforeAll, beforeEach, describe, expect, it, vi } from 'vitest';
import {
  bare,
  businessOfRequest,
  businessRoles,
  callsAs,
  languagesOf,
  mapSettings,
  Memberships,
  pagePolicy,
  platformRoles,
  portalApp,
  problem,
  problems,
  relay,
  relayDetail,
  requireRequestHeader,
  Service,
  ServiceError,
  SessionCodec,
  SignIn,
  TenantRegistry,
  TenantResolver,
  withoutNulls,
  worksOnlyFor,
  ZitadelApi,
  ZitadelPeople,
} from '../src/index.ts';
import { Stub, tenantJson } from '../src/testing.ts';
import { FakeIdp } from './fake-idp.ts';

describe('who calls the services', () => {
  afterEach(() => callsAs('', undefined));

  it('says its name and its key to the services, and to nobody else', async () => {
    const service = await Stub.start();
    service.on('GET', '/tenants', { json: [] });
    service.on('POST', '/oauth/v2/token', { json: { access_token: 't', expires_in: 60 } });
    service.on('GET', '/management', { json: {} });
    const said = (path: string) => service.requests.filter((r) => r.path === path).map((r) => [r.headers['x-pta-caller'], r.headers['x-pta-caller-key']]);

    await new Service('pta-tenant', service.url).get('/tenants');
    callsAs('pta-admin-portal', 'its-key');
    await new Service('pta-tenant', service.url).get('/tenants', { headers: { 'X-PTA-Caller': 'somebody else' } });
    expect(said('/tenants')).toEqual([[undefined, undefined], ['pta-admin-portal', 'its-key']]);

    await new Service('zitadel', service.url, 1000, false).get('/management');
    expect(said('/management')).toEqual([[undefined, undefined]]);
    await service.close();
  });
});

describe('the map settings', () => {
  afterEach(() => vi.unstubAllEnvs());

  it("are swisstopo's for Switzerland and Liechtenstein, unless set", () => {
    vi.stubEnv('PTA_MAP_TILES_URL', '');
    vi.stubEnv('NODE_ENV', 'production');
    expect(mapSettings().tiles).toMatch(/^https:\/\/wmts\.geo\.admin\.ch\/.*\{z\}\/\{x\}\/\{y\}/);
    expect(mapSettings().attribution).toContain('swisstopo');
    expect(mapSettings().countries).toEqual(['CH', 'LI']);
    vi.stubEnv('PTA_MAP_TILES_URL', 'https://tiles.example/{z}/{x}/{y}.png?key=k');
    vi.stubEnv('PTA_MAP_ATTRIBUTION', 'Someone');
    vi.stubEnv('PTA_MAP_COUNTRIES', 'PT, FR');
    expect(mapSettings()).toEqual({ tiles: 'https://tiles.example/{z}/{x}/{y}.png?key=k', attribution: 'Someone', countries: ['PT', 'FR'] });
  });
});

describe('problems', () => {
  it('relays a client error with the message for its status, a generic one otherwise', () => {
    const messages = (status: number) => (status === 409 ? 'Already done.' : null);
    expect(relay(new ServiceError('booking', 409, {}), messages, 'Down.').body())
      .toEqual({ title: 'Conflict', status: 409, detail: 'Already done.' });
    expect(relay(new ServiceError('booking', 400, {}), messages, 'Down.').detail).toBe('The request is not valid.');
  });

  it('keeps a problem of ours, and calls anything else unavailable', () => {
    expect(relay(problem(422, 'No.'), () => null, 'Down.').detail).toBe('No.');
    expect(relay(new ServiceError('booking', 503, {}), () => null, 'Down.').body())
      .toEqual({ title: 'Bad Gateway', status: 502, detail: 'Down.' });
    expect(relay(new Error('socket hang up'), () => null, 'Down.').status).toBe(502);
  });

  it('relays the service own detail', () => {
    expect(relayDetail(new ServiceError('customer', 422, { detail: 'The quota cannot go down.' }), 'Down.').detail)
      .toBe('The quota cannot go down.');
    expect(relayDetail(new ServiceError('customer', 404, 'not json'), 'Down.').detail).toBe('Not found.');
  });

  it('answers problem documents', async () => {
    const app = express();
    app.get('/x', () => {
      throw problem(422, 'Unprocessable.', 'Code');
    });
    app.use(problems);
    const res = await request(app).get('/x');
    expect(res.status).toBe(422);
    expect(res.type).toBe('application/problem+json');
    expect(res.body).toEqual({ title: 'Unprocessable Content', status: 422, detail: 'Unprocessable.', code: 'Code' });
  });
});

describe('JSON answered', () => {
  it('leaves nulls out, as Jackson non-null did', async () => {
    const app = portalApp(false);
    app.get('/x', (_req, res) => res.json({ a: 1, b: null, c: { d: null, e: [null, 2] } }));
    expect((await request(app).get('/x')).text).toBe('{"a":1,"c":{"e":[null,2]}}');
    expect(JSON.stringify({ x: null }, withoutNulls)).toBe('{}');
  });

  it('refuses a state-changing call without the request header', async () => {
    const app = portalApp(false);
    app.use(requireRequestHeader);
    app.post('/x', (_req, res) => res.status(204).end());
    app.get('/x', (_req, res) => res.status(204).end());
    app.use(problems);
    expect((await request(app).post('/x')).body.detail).toBe('Missing X-PTA-Request header.');
    expect((await request(app).post('/x').set('X-PTA-Request', '1')).status).toBe(204);
    expect((await request(app).get('/x')).status).toBe(204);
  });
});

describe('memberships', () => {
  const claim = {
    'fabien-gerard:coach': { 1: 'platform' }, 'lucia-nunez:staff': {}, 'lucia-nunez:coach': {},
    'lucia-nunez:other': {}, operator: {},
  };

  it('reads the roles per business', () => {
    const m = Memberships.of(claim);
    expect(m.businesses()).toEqual(['fabien-gerard', 'lucia-nunez']);
    expect([...m.roles('lucia-nunez')].sort()).toEqual(['coach', 'staff']);
    expect(m.withRole('coach')).toEqual(['fabien-gerard', 'lucia-nunez']);
    expect(Memberships.of(['a:staff', 'b:coach']).member('b')).toBe(true);
    expect(Memberships.of(undefined).businesses()).toEqual([]);
    expect(Memberships.of({ 'odd:name:owner': {} }).roles('odd:name')).toEqual(new Set(['owner']));
  });

  it('tells the platform roles apart', () => {
    expect(platformRoles(claim)).toEqual(['operator']);
    expect(platformRoles('nonsense')).toEqual([]);
  });

  it('gives the roles of the business only; an owner is staff too', () => {
    expect([...businessRoles(['staff', 'offline_access'], claim, 'fabien-gerard')].sort()).toEqual(['coach', 'offline_access']);
    expect([...businessRoles([], { 'x:owner': {} }, 'x')].sort()).toEqual(['owner', 'staff']);
    expect([...businessRoles(['operator'], claim, undefined)]).toEqual(['operator']);
  });

  it('speaks the business languages, else the configured ones', () => {
    const business = { tenant: { id: 'x', name: 'X', brand: { languages: ['de', 'fr'], defaultLanguage: 'fr' } }, assets: [] };
    expect(languagesOf(business, ['en'], 'en')).toEqual({ languages: ['de', 'fr'], defaultLanguage: 'fr' });
    expect(languagesOf(undefined, ['fr', 'en'], 'it')).toEqual({ languages: ['fr', 'en'], defaultLanguage: 'fr' });
  });
});

describe('session codec', () => {
  it('seals and opens; another key or a change opens nothing', () => {
    const codec = new SessionCodec('secret');
    const sealed = codec.seal({ a: 1 });
    expect(codec.open(sealed)).toEqual({ a: 1 });
    expect(new SessionCodec('other').open(sealed)).toBeUndefined();
    expect(codec.open(`${sealed.slice(0, -2)}AA`)).toBeUndefined();
  });
});

describe('a host', () => {
  it('is kept in lower case without its port; only a port is dropped after a colon', () => {
    expect(bare(' Office.Example.CH:8085 ')).toBe('office.example.ch');
    expect(bare('[::1]:8081')).toBe('[::1]');
    expect(bare('[::1]')).toBe('[::1]');
    expect(bare('www:move.example.ch')).toBe('www:move.example.ch');
    expect(bare(undefined)).toBe('');
  });
});

describe('the business by host', () => {
  let tenant: Stub;
  beforeAll(async () => {
    tenant = await Stub.start();
  });
  afterAll(() => tenant.close());
  beforeEach(() => tenant.reset());

  function app(resolver: TenantResolver) {
    const a = portalApp(false);
    a.use('/api', businessOfRequest(resolver), (req, res) => res.json(req.pta));
    a.use(problems);
    return a;
  }

  it('serves the business of the host, asked once', async () => {
    tenant.on('GET', '/tenants/by-host/lucia.example.ch', { json: tenantJson('lucia-nunez', 'Lucia') }, { portal: 'WWW' });
    tenant.on('GET', '/tenants/lucia-nunez/assets', { json: [] });
    const resolver = new TenantResolver(new TenantRegistry(new Service('tenant', tenant.url)), 'WWW', undefined);
    const a = app(resolver);
    const res = await request(a).get('/api/x').set('Host', 'Lucia.example.ch:8081');
    expect(res.status).toBe(200);
    expect(res.body.tenant).toBe('lucia-nunez');
    expect(res.body.origin).toBe('http://Lucia.example.ch:8081');
    await request(a).get('/api/x').set('Host', 'lucia.example.ch');
    expect(tenant.received('GET', '/tenants/by-host/lucia.example.ch')).toHaveLength(1);
  });

  it('answers 404 at a host of no business, 503 for a suspended one', async () => {
    tenant.on('GET', '/tenants/by-host/closed.example.ch', { json: tenantJson('closed', 'Closed Gym', { status: 'SUSPENDED' }) });
    tenant.on('GET', '/tenants/closed/assets', { json: [] });
    const a = app(new TenantResolver(new TenantRegistry(new Service('tenant', tenant.url)), 'WWW', undefined));
    const unknown = await request(a).get('/api/x').set('Host', 'nobody.example.ch');
    expect(unknown.status).toBe(404);
    expect(unknown.body.detail).toBe("No business's portal at nobody.example.ch");
    const closed = await request(a).get('/api/x').set('Host', 'closed.example.ch');
    expect(closed.status).toBe(503);
    expect(closed.body).toMatchObject({ code: 'BusinessSuspended', detail: 'Closed Gym is closed for the moment.' });
  });

  it('does not keep a failure', async () => {
    const resolver = new TenantResolver(new TenantRegistry(new Service('tenant', tenant.url)), 'WWW', undefined);
    tenant.on('GET', '/tenants/by-host/x.ch', { status: 500 });
    expect((await request(app(resolver)).get('/api/x').set('Host', 'x.ch')).status).toBe(502);
    tenant.on('GET', '/tenants/by-host/x.ch', { json: tenantJson('x', 'X') });
    tenant.on('GET', '/tenants/x/assets', { json: [] });
    expect((await request(app(resolver)).get('/api/x').set('Host', 'x.ch')).body.tenant).toBe('x');
  });

  it('serves the fixed business whatever the host', async () => {
    const a = app(new TenantResolver(new TenantRegistry(new Service('tenant', tenant.url)), 'WWW', ' fixed '));
    expect((await request(a).get('/api/x').set('Host', 'any.ch')).body).toEqual({ tenant: 'fixed' });
    expect(tenant.requests).toHaveLength(0);
  });
});

describe('sign-in', () => {
  let idp: FakeIdp;
  let signIn: SignIn;
  let app: express.Express;

  beforeAll(async () => {
    idp = await FakeIdp.start();
  });
  afterAll(() => idp.close());

  beforeEach(() => {
    idp.expiresIn = 300;
    idp.roles = ['operator', 'lucia-nunez:coach'];
    signIn = new SignIn({
      issuer: idp.issuer, clientId: 'pta-test', clientSecret: 'secret', secureCookies: false,
    });
    app = portalApp(false);
    signIn.routes(app);
    app.get('/me', async (req, res) => res.json((await signIn.user(req, res)) ?? { anonymous: true }));
    app.use('/staff', signIn.required(), (_req, res) => res.send('inside'));
    app.use(problems);
  });

  function cookieHeader(res: request.Response, jar: Map<string, string> = new Map()): Map<string, string> {
    for (const c of ([] as string[]).concat(res.headers['set-cookie'] ?? [])) {
      const [pair] = c.split(';');
      const [name, ...value] = pair.split('=');
      if (/Expires=Thu, 01 Jan 1970/.test(c)) jar.delete(name);
      else jar.set(name, value.join('='));
    }
    return jar;
  }

  const header = (jar: Map<string, string>) => [...jar].map(([k, v]) => `${k}=${v}`).join('; ');

  async function signedIn(returnFrom = '/login?ui_locales=fr&other=x') {
    const start = await request(app).get(returnFrom);
    expect(start.status).toBe(302);
    const jar = cookieHeader(start);
    const { code, state } = idp.authorize(start.headers.location);
    const back = await request(app).get(`/login?code=${code}&state=${state}`).set('Cookie', header(jar));
    cookieHeader(back, jar);
    return { start, back, jar };
  }

  it('sends to the provider with PKCE, the scopes and the language', async () => {
    const start = await request(app).get('/login?ui_locales=fr&pta_mode=dark&other=x');
    const url = new URL(start.headers.location);
    expect(url.origin + url.pathname).toBe(`${idp.issuer}/oauth/v2/authorize`);
    expect(url.searchParams.get('scope')).toBe('openid profile email offline_access urn:zitadel:iam:user:metadata');
    expect(url.searchParams.get('code_challenge_method')).toBe('S256');
    expect(url.searchParams.get('redirect_uri')).toMatch(/^http:\/\/127\.0\.0\.1:\d+\/login$/);
    expect(url.searchParams.get('ui_locales')).toBe('fr');
    expect(url.searchParams.has('pta_mode')).toBe(false);
    expect(url.searchParams.has('prompt')).toBe(false);
    expect(url.searchParams.has('other')).toBe(false);
  });

  it('opens the session from the code, with the claims and the platform roles', async () => {
    const { back, jar } = await signedIn();
    expect(back.status).toBe(302);
    expect(back.headers.location).toBe('/');
    const me = await request(app).get('/me').set('Cookie', header(jar));
    expect(me.body).toMatchObject({ sub: 'u-1', roles: ['operator'], claims: { name: 'Alice Martin' } });
    const cookie = String(back.headers['set-cookie']);
    expect(cookie).toMatch(/HttpOnly/);
    expect(cookie).toMatch(/SameSite=Lax/);
  });

  it('refuses a code without the sign-in it answers', async () => {
    const start = await request(app).get('/login');
    const { code, state } = idp.authorize(start.headers.location);
    expect((await request(app).get(`/login?code=${code}&state=${state}`)).status).toBe(401);
  });

  it('sends a page asked for anonymously to the sign-in, back to it afterwards; the API answers 401', async () => {
    const page = await request(app).get('/staff/customers?x=1');
    expect(page.status).toBe(302);
    const jar = cookieHeader(page);
    const { code, state } = idp.authorize(page.headers.location);
    const back = await request(app).get(`/login?code=${code}&state=${state}`).set('Cookie', header(jar));
    expect(back.headers.location).toBe('/staff/customers?x=1');
    expect((await request(app).get('/staff/api/x')).status).toBe(401);
    const api = portalApp(false);
    api.use(signIn.required(), (_req, res) => res.send('x'));
    api.use(problems);
    expect((await request(api).get('/api/me')).status).toBe(401);
  });

  it('refreshes expired tokens, and ends a session the provider ended', async () => {
    idp.expiresIn = 5;
    const { jar } = await signedIn();
    idp.claims = { sub: 'u-1', name: 'Alice M.' };
    const refreshed = await request(app).get('/me').set('Cookie', header(jar));
    expect(refreshed.body.claims.name).toBe('Alice M.');
    expect(idp.tokenRequests.at(-1)!.get('grant_type')).toBe('refresh_token');
    cookieHeader(refreshed, jar);
    idp.refreshTokens.clear();
    const ended = await request(app).get('/me').set('Cookie', header(jar));
    expect(ended.body).toEqual({ anonymous: true });
    expect(String(ended.headers['set-cookie'])).toMatch(/pta_session=;/);
  });

  it('refreshes once for a page asking for several things at a time', async () => {
    idp.expiresIn = 5;
    const { jar } = await signedIn();
    const before = idp.tokenRequests.length;
    const asked = await Promise.all([1, 2, 3].map(() => request(app).get('/me').set('Cookie', header(jar))));
    expect(asked.map((a) => a.body.sub)).toEqual(['u-1', 'u-1', 'u-1']);
    // and for one which was on its way with the cookie of before
    expect((await request(app).get('/me').set('Cookie', header(jar))).body.sub).toBe('u-1');
    expect(idp.tokenRequests.length - before).toBe(1);
  });

  it('signs out at the provider, back home', async () => {
    const { jar } = await signedIn();
    const out = await request(app).get('/logout').set('Cookie', header(jar));
    const url = new URL(out.headers.location);
    expect(url.pathname).toBe('/oidc/v1/end_session');
    expect(url.searchParams.get('id_token_hint')).toBeTruthy();
    expect(url.searchParams.get('post_logout_redirect_uri')).toMatch(/^http:\/\/127\.0\.0\.1:\d+\/$/);
    expect(String(out.headers['set-cookie'])).toMatch(/pta_session=;/);
    expect((await request(app).get('/logout')).headers.location).toBe('/');
  });

  describe('with a second factor', () => {
    let demo: boolean;
    const PASSWORD_ONLY = { sub: 'u-1', name: 'Alice Martin', amr: ['pwd'] };
    const WITH_AN_APP = { ...PASSWORD_ONLY, amr: ['pwd', 'otp', 'mfa'] };

    beforeEach(() => {
      demo = false;
      signIn = new SignIn({ issuer: idp.issuer, clientId: 'pta-test', clientSecret: 'secret', secureCookies: false, secondFactor: true });
      app = portalApp(false);
      app.use((req, _res, next) => { req.pta = { tenant: 'demo', business: { tenant: { id: 'demo', name: 'Demo', demo }, assets: [] } }; next(); });
      signIn.routes(app);
      app.get('/second-factor', signIn.secondFactorPage('BACKOFFICE', (req) => req.pta.tenant));
      app.use(signIn.required(), (_req, res) => res.send('inside'));
      app.use(problems);
    });
    afterAll(() => { idp.claims = { sub: 'u-1', name: 'Alice Martin' }; });

    const open = (jar: Map<string, string>, path = '/team') => request(app).get(path).set('Cookie', header(jar));
    async function through(start: request.Response, jar: Map<string, string>) {
      cookieHeader(start, jar);
      const { code, state } = idp.authorize(start.headers.location);
      const back = await request(app).get(`/login?code=${code}&state=${state}`).set('Cookie', header(jar));
      cookieHeader(back, jar);
      return back;
    }

    it('lets in who gave it, for as long as their session lasts', async () => {
      idp.claims = WITH_AN_APP;
      idp.expiresIn = 5;
      const { jar } = await signedIn('/login');
      // the refreshed token says nothing of it
      idp.claims = { sub: 'u-1', name: 'Alice M.' };
      for (let i = 0; i < 2; i++) {
        const page = await open(jar);
        expect(page.text).toBe('inside');
        cookieHeader(page, jar);
      }
      expect(idp.tokenRequests.at(-1)!.get('grant_type')).toBe('refresh_token');
    });

    it('a password alone: signs in once more, and back to the page asked for when the second factor is given', async () => {
      idp.claims = PASSWORD_ONLY;
      const { jar } = await signedIn('/login');
      const again = await open(jar, '/team?x=1');
      expect([again.status, again.headers.location.startsWith(`${idp.issuer}/oauth/v2/authorize`)]).toEqual([302, true]);
      idp.claims = WITH_AN_APP;
      expect((await through(again, jar)).headers.location).toBe('/team?x=1');
      expect((await open(jar)).text).toBe('inside');
    });

    it('a password alone once more: says what is missing, and does not go round in circles', async () => {
      idp.claims = PASSWORD_ONLY;
      const { jar } = await signedIn('/login');
      await through(await open(jar), jar);
      const told = await request(app).get('/team').set('Cookie', header(jar)).set('Accept-Language', 'fr-CH,fr;q=0.9');
      expect(told.status).toBe(403);
      expect(told.text).toContain('Un second facteur est nécessaire');
      expect(told.text).toContain('href="/logout"');
      // not even after the tokens are refreshed, nor by signing in to the same session
      expect((await open(jar, '/login')).headers.location).toBe('/');
    });

    it('answers no call of the page, nor any change, with a password alone', async () => {
      idp.claims = PASSWORD_ONLY;
      const { jar } = await signedIn('/login');
      expect((await open(jar, '/api/team')).status).toBe(401);
      expect((await request(app).post('/api/team').set('Cookie', header(jar))).status).toBe(401);
      // what the identity provider does not say counts as a password alone
      const silent = signIn.sessionCookie({ sub: 'u-2', amr: 'mfa' });
      expect((await request(app).get('/api/team').set('Cookie', silent)).status).toBe(401);
    });

    it('asks for none at a demonstration business', async () => {
      demo = true;
      idp.claims = PASSWORD_ONLY;
      const { jar } = await signedIn('/login');
      expect((await open(jar)).text).toBe('inside');
    });

    it('leads to the page where one sees to one’s own', async () => {
      expect((await request(app).get('/second-factor')).headers.location)
        .toBe(`${idp.issuer}/ui/v2/login/second-factor?business=demo&portal=BACKOFFICE`);
    });
  });

  it('takes test sessions', async () => {
    const cookie = signIn.sessionCookie({ sub: 'u-2', name: 'Bob' }, ['staff']);
    const me = await request(app).get('/me').set('Cookie', cookie);
    expect(me.body).toMatchObject({ sub: 'u-2', roles: ['staff'] });
  });
});

describe("a page's policy", () => {
  it('runs the scripts written in the page as built, and no other', () => {
    const policy = pagePolicy('<head><script>dark()</script></head><script src="main.js" type="module"></script>');
    // echo -n 'dark()' | openssl dgst -sha256 -binary | base64
    expect(policy).toContain("script-src 'self' 'sha256-fNefTR34fI4AKL70MFDWngBjZzPD/E9oLjTl18ee/nA=';");
    expect(policy).toContain("frame-ancestors 'none'");
  });

  it('shows the pictures of the map server, wherever it is', () => {
    expect(pagePolicy('', 'https://tiles.example/{z}/{x}/{y}.png?key=k')).toContain("img-src 'self' data: blob: https://tiles.example;");
    expect(pagePolicy('', 'https://{s}.tiles.example/{z}/{x}/{y}.png')).toContain('blob: https://*.tiles.example;');
    expect(pagePolicy('', '')).toContain("img-src 'self' data: blob:;");
  });

  it('is not for the other answers, which run nothing', async () => {
    const app = portalApp(false);
    app.get('/drawing', (_req, res) => void res.type('image/svg+xml').send('<svg/>'));
    app.get('/stricter', (_req, res) => void res.set('Content-Security-Policy', 'sandbox').end());
    const { headers } = await request(app).get('/drawing');
    expect(headers['content-security-policy']).toMatch(/^default-src 'none';.*frame-ancestors 'none'$/);
    expect([headers['x-content-type-options'], headers['x-frame-options']]).toEqual(['nosniff', 'DENY']);
    expect((await request(app).get('/stricter')).headers['content-security-policy']).toBe('sandbox');
  });
});

describe('the SPA', () => {
  it('is served from a folder given relative to the working directory', async () => {
    const { mkdtempSync, writeFileSync } = await import('node:fs');
    const { tmpdir } = await import('node:os');
    const path = await import('node:path');
    const dir = mkdtempSync(path.join(tmpdir(), 'spa-'));
    writeFileSync(path.join(dir, 'index.html'), '<app-root></app-root>');
    const { spa } = await import('../src/portal.ts');
    const app = express();
    spa(app, { dist: path.relative(process.cwd(), dir) });
    const page = await request(app).get('/some/route');
    expect([page.status, page.text]).toEqual([200, '<app-root></app-root>']);
    // what the build names by its content is kept for good, in whichever case; the rest is checked again
    for (const file of ['main-GZB5MA62.js', 'chunk-BJCoc1pC.js', 'chunk-Cr7nR_v3.js', 'plain.js']) writeFileSync(path.join(dir, file), '');
    const cached = async (file: string) => (await request(app).get(`/${file}`)).headers['cache-control'].includes('immutable');
    expect(await Promise.all(['main-GZB5MA62.js', 'chunk-BJCoc1pC.js', 'chunk-Cr7nR_v3.js', 'plain.js'].map(cached)))
      .toEqual([true, true, true, false]);
    // a file of an earlier build: the index, not kept
    expect((await request(app).get('/chunk-00000000.js')).headers['cache-control']).toBe('no-cache');
  });
});

describe('someone who lost their phone', () => {
  let zitadel: Stub;
  let people: ZitadelPeople;
  const USER = '/v2/users/u-1';
  beforeAll(async () => { zitadel = await Stub.start(); });
  afterAll(() => zitadel.close());
  beforeEach(() => {
    zitadel.reset();
    zitadel.on('POST', '/oauth/v2/token', { json: { access_token: 't', expires_in: 300 } });
    zitadel.on('POST', '/v2/users', { json: { result: [{ userId: 'u-1', state: 'USER_STATE_ACTIVE' }] } });
    zitadel.on('DELETE', /^\/v2\/users\/u-1\//, { json: {} });
    zitadel.on('POST', `${USER}/unlock`, { json: {} });
    people = new ZitadelPeople(new ZitadelApi(zitadel.url, 'c', 's'), 'p');
  });
  const factors = (...result: object[]) => zitadel.on('POST', `${USER}/authentication_factors/_search`, { json: { result } });
  const removed = () => zitadel.received('DELETE', /./).map((r) => r.path);

  it('has every second factor removed', async () => {
    factors({ state: 'AUTH_FACTOR_STATE_READY', otp: {} }, { state: 'AUTH_FACTOR_STATE_READY', u2f: { id: '7', name: 'key' } });
    expect(await people.removeSecondFactors('u-1')).toBe(true);
    expect(removed()).toEqual([`${USER}/totp`, `${USER}/u2f/7`]);
    expect(zitadel.received('POST', `${USER}/unlock`)).toHaveLength(0);
  });

  it('is let in again when locked out, even with none left: the first time may have stopped halfway', async () => {
    factors();
    expect(await people.removeSecondFactors('u-1')).toBe(false);
    zitadel.on('POST', '/v2/users', { json: { result: [{ userId: 'u-1', state: 'USER_STATE_LOCKED' }] } });
    expect(await people.removeSecondFactors('u-1')).toBe(true);
    expect(zitadel.received('POST', `${USER}/unlock`)).toHaveLength(1);
  });

  it('is helped by the owner of the only business they work for, and who is no more than that', () => {
    const grant = (...roleKeys: string[]) => ({ id: 'g', userId: 'u-1', roleKeys });
    expect(worksOnlyFor('a', undefined)).toBe(true);
    expect(worksOnlyFor('a', grant('a:coach', 'a:staff'))).toBe(true);
    for (const other of ['a:owner', 'b:coach', 'aa:staff', 'operator']) expect(worksOnlyFor('a', grant('a:coach', other)), other).toBe(false);
  });
});
