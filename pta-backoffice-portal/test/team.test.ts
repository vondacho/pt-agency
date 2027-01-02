import request from 'supertest';
import { afterAll, beforeAll, beforeEach, describe, expect, it } from 'vitest';
import { Accounts, LUCIA } from '../features/steps/accounts.ts';
import { backOffice } from './setup.ts';

const MARCO = 'c0000000-0000-0000-0000-000000000002';
const FABIEN = 'c0000000-0000-0000-0000-000000000011';
const NINA = 'c0000000-0000-0000-0000-000000000009';
const NEW = { firstName: ' Nina ', lastName: 'Keller', address: ' Nina@Example.ch ', roles: ['coach'] };
const accounts = new Accounts();
let bo: Awaited<ReturnType<typeof backOffice>>;
let owner: string;
beforeAll(async () => {
  bo = await backOffice('fabien-gerard', {}, accounts);
  owner = bo.as('fabien', { 'fabien-gerard': ['owner'] });
});
afterAll(() => bo.stub.close());
beforeEach(() => {
  accounts.forget();
  bo.stub.reset();
  bo.stub.on('GET', '/instructors/accounts', { json: [{ id: 'i2', name: 'Marco Rossi', account: MARCO }] });
  bo.stub.on('POST', '/instructors', { status: 201, json: { id: 'i9', name: 'Nina Keller' } });
  bo.stub.on('POST', '/instructors/i2/departure', { json: { sessions: 3 } });
  bo.stub.on('POST', '/team-welcomes', { status: 204 });
});
const call = (method: 'get' | 'post' | 'put' | 'delete', path: string, body?: object, cookie = owner) =>
  request(bo.app)[method](`/api/team${path}`).set('Cookie', cookie).set('X-PTA-Request', '1').send(body);

describe('the team', () => {
  it('is the owner of this business’s only', async () => {
    for (const cookie of [bo.as('dana', { 'fabien-gerard': ['staff', 'coach'] }), bo.as('lucia', { 'lucia-nunez': ['owner'] })]) {
      for (const [method, path] of [['get', ''], ['post', ''], ['put', `/${MARCO}`], ['delete', `/${MARCO}`], ['get', `/${MARCO}/departure`], ['post', `/${MARCO}/invitation`], ['delete', `/${MARCO}/second-factor`]] as const) {
        expect((await call(method, path, method === 'get' ? undefined : NEW, cookie)).status, `${method} ${path}`).toBe(403);
      }
    }
    expect(accounts.of('marco@example.ch').roles).toEqual(['fabien-gerard:coach']);
  });

  it('answers the same for who has an account already and who has none', async () => {
    const made = await call('post', '', NEW);
    const known = await call('post', '', { firstName: 'Nina', lastName: 'Keller', address: 'lucia@example.ch', roles: ['coach'] });
    expect([made.status, made.body]).toEqual([201, { name: 'Nina Keller', told: true }]);
    expect([known.status, known.body]).toEqual([made.status, made.body]);
    expect(bo.stub.received('POST', '/instructors').map((r) => r.body)).toEqual([{ name: 'Nina Keller', account: NINA }, { name: 'Nina Keller', account: LUCIA }]);
    expect(bo.stub.received('POST', '/team-welcomes').map((r) => [r.headers['x-pta-tenant'], r.body])).toEqual([['fabien-gerard', { address: 'lucia@example.ch', roles: ['COACH'] }]]);
  });

  it('never gives nor takes another role than coach and staff here', async () => {
    expect((await call('post', '', { ...NEW, roles: ['owner'] })).body.code).toBe('RoleMissing');
    await call('post', '', { ...NEW, address: 'lucia@example.ch', roles: ['staff', 'owner', 'operator'] });
    expect([...accounts.of('lucia@example.ch').roles].sort()).toEqual(['fabien-gerard:staff', 'lucia-nunez:coach', 'lucia-nunez:owner']);
    expect((await call('delete', `/${LUCIA}`)).status).toBe(200);
    expect([...accounts.of('lucia@example.ch').roles].sort()).toEqual(['lucia-nunez:coach', 'lucia-nunez:owner']);
  });

  it('knows nobody of another business', async () => {
    for (const id of [LUCIA, 'nobody', '..%2Fusers']) {
      for (const [method, path] of [['put', ''], ['delete', ''], ['get', '/departure'], ['post', '/invitation'], ['delete', '/second-factor']] as const) {
        const res = await call(method, `/${id}${path}`, { roles: ['coach'] });
        expect([res.status, res.body.code], `${method} ${id}${path}`).toEqual([404, 'NotInTeam']);
      }
    }
  });

  it('resets no second factor of an owner, nor of who works elsewhere too, and does not say why', async () => {
    accounts.of('marco@example.ch').roles.push('lucia-nunez:staff');
    for (const address of ['marco@example.ch', 'fabien@example.ch']) {
      accounts.of(address).factor = true;
      const res = await call('delete', `/${accounts.of(address).id}/second-factor`);
      expect([res.status, res.body.code, JSON.stringify(res.body).includes('lucia')]).toEqual([409, 'OperatorOnly', false]);
      expect(accounts.of(address).factor).toBe(true);
    }
    expect(bo.stub.received('POST', '/second-factor-removals')).toHaveLength(0);
  });

  it('writes to who lost their phone, for this business', async () => {
    accounts.of('marco@example.ch').factor = true;
    bo.stub.on('POST', '/second-factor-removals', { status: 204 });
    expect((await call('delete', `/${MARCO}/second-factor`)).body).toEqual({ told: true });
    expect(bo.stub.received('POST', '/second-factor-removals').map((r) => [r.headers['x-pta-tenant'], r.body.address])).toEqual([['fabien-gerard', 'marco@example.ch']]);
  });

  it('keeps its owners, who may coach too', async () => {
    expect((await call('delete', `/${FABIEN}`)).body.code).toBe('OwnerStays');
    expect((await call('put', `/${FABIEN}`, { roles: ['coach'] })).status).toBe(200);
    expect(accounts.of('fabien@example.ch').roles).toEqual(['fabien-gerard:owner', 'fabien-gerard:coach']);
    expect((await call('put', `/${FABIEN}`, { roles: [] })).status).toBe(200);
    expect(accounts.of('fabien@example.ch').roles).toContain('fabien-gerard:owner');
  });

  it('loses the sessions of who no longer coaches, not their other role', async () => {
    const res = await call('put', `/${MARCO}`, { roles: ['staff'] });
    expect(res.body.sessions).toBe(3);
    expect(accounts.of('marco@example.ch').roles).toEqual(['fabien-gerard:staff']);
  });

  it('finishes what stopped halfway, once', async () => {
    bo.stub.on('POST', '/instructors', { status: 503 });
    const stopped = await call('post', '', NEW);
    expect([stopped.status, stopped.body.code]).toEqual([502, 'NotFinished']);
    expect(accounts.of('nina@example.ch')).toMatchObject({ roles: [], invited: 0 });
    bo.stub.on('POST', '/instructors', { status: 200, json: {} });
    expect((await call('post', '', NEW)).status).toBe(201);
    expect(accounts.of('nina@example.ch')).toMatchObject({ roles: ['fabien-gerard:coach'], invited: 1 });
    // a coach pta-booking does not know: said, for the owner to do it again
    const listed = (await call('get', '')).body.members.find((m: any) => m.id === NINA);
    expect(listed).toMatchObject({ name: 'Nina Keller', coach: true, waiting: true, unfinished: true });
  });

  it.each([[['coach'], 'WORKSPACE'], [['staff'], 'BACKOFFICE'], [['coach', 'staff'], 'BACKOFFICE']])(
    'invites %j to the portal where they work: %s', async (roles, portal) => {
      expect((await call('post', '', { ...NEW, roles })).status).toBe(201);
      expect(accounts.of('nina@example.ch').leadsTo).toBe(`fabien-gerard ${portal}`);
      expect((await call('post', `/${NINA}/invitation`)).status).toBe(204);
      expect(accounts.of('nina@example.ch')).toMatchObject({ invited: 2, leadsTo: `fabien-gerard ${portal}` });
    });

  it('says that the e-mail did not leave: they are in the team all the same', async () => {
    bo.stub.on('POST', '/team-welcomes', { status: 502, json: { code: 'EmailNotSent' } });
    const res = await call('post', '', { ...NEW, address: 'lucia@example.ch' });
    expect([res.status, res.body.told]).toEqual([201, false]);
  });

  it('writes no e-mail with what looks like a link', async () => {
    for (const firstName of ['https://evil.test', '<b>', 'a@b', '']) expect((await call('post', '', { ...NEW, firstName })).body.code).toBe('NameInvalid');
    for (const address of ['nina', 'a@b', 'a@b.ch, c@d.ch', '"x"@y.ch']) expect((await call('post', '', { ...NEW, address })).body.code).toBe('InvalidAddress');
    expect(accounts.rolesOf('Nina')).toEqual([]);
  });

  it('invites again only who has not accepted', async () => {
    expect((await call('post', `/${MARCO}/invitation`)).body.code).toBe('NotWaiting');
  });

  it('says when it is not set up; the rest works', async () => {
    const without = await backOffice('fabien-gerard');
    const cookie = without.as('fabien', { 'fabien-gerard': ['owner'] });
    const res = await request(without.app).get('/api/team').set('Cookie', cookie);
    expect([res.status, res.body.code]).toEqual([503, 'TeamNotSetUp']);
    expect((await request(without.app).get('/api/me').set('Cookie', cookie)).status).toBe(200);
    await without.stub.close();
  });
});
