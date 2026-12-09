import { randomUUID } from 'node:crypto';
import request from 'supertest';
import { afterAll, beforeAll, beforeEach, describe, expect, it } from 'vitest';
import { ALICE, site, type Site } from './setup.ts';

const ACCOUNT = 'kc-erin';
const NEW = randomUUID();
const KNOWN = randomUUID();
const PROFILE = { salutation: 'Ms', birth: '1992-03-04', gender: 'FEMALE', phone: '+41791112233',
  delivery: { streetNo: 'Rue du Lac 3', zip: '1003', city: 'Lausanne', country: 'CH' } };
const USERS = '/admin/realms/pta/users';

/** Signing up: the participant's profile, then the account linked to the participant (new or already known). */
describe('signing up', () => {
  let s: Site;
  let erin: string;
  beforeAll(async () => {
    s = await site();
    erin = s.as(ACCOUNT, { email: 'erin@example.test', email_verified: true, given_name: 'Erin', family_name: 'Novak' });
  });
  afterAll(() => s.stub.close());
  let linkedTo: unknown[];
  beforeEach(() => {
    s.stub.reset();
    linkedTo = [];
    s.stub.on('GET', '/customers', { json: [] });
    s.stub.on('POST', '/customers', { status: 201, json: { id: NEW } });
    s.stub.on('POST', '/realms/pta/protocol/openid-connect/token', { json: { access_token: 'admin-token' } });
    s.stub.on('GET', USERS, () => ({ json: linkedTo }));
    s.stub.on('GET', `${USERS}/${ACCOUNT}`, { json: { id: ACCOUNT, username: 'erin', attributes: {
      customers: ['luisa-castaneda/31000000-0000-0000-0000-000000000001', 'francois-marques/old'], locale: ['fr'] } } });
    s.stub.on('PUT', `${USERS}/${ACCOUNT}`, { status: 204 });
  });
  const signUp = (cookie: string | undefined, body: unknown = PROFILE) => {
    const r = request(s.app).post('/api/me/participant').set('X-PTA-Request', '1');
    return (cookie ? r.set('Cookie', cookie) : r).send(body as object);
  };
  const linked = () => s.stub.received('PUT', `${USERS}/${ACCOUNT}`).map((r) => r.body.attributes.customers);

  it('creates a participant from the account and the profile, then links it', async () => {
    const done = await signUp(erin);
    expect(done.status).toBe(201);
    expect(done.body).toEqual({ participant: NEW, known: false });
    expect(s.stub.received('GET', '/customers')[0].query.get('email')).toBe('eq:erin@example.test');
    expect(s.stub.received('POST', '/customers')[0].body).toMatchObject({ firstName: { content: 'Erin' }, lastName: { content: 'Novak' },
      email: { address: 'erin@example.test' }, birth: { date: '1992-03-04' }, gender: 'FEMALE', delivery: { city: 'Lausanne' },
      phone: { number: '+41791112233' } });
    // the other businesses' links and the other attributes kept, this business's replaced
    expect(linked()).toEqual([['luisa-castaneda/31000000-0000-0000-0000-000000000001', `francois-marques/${NEW}`]]);
    expect(s.stub.received('PUT', `${USERS}/${ACCOUNT}`)[0].body.attributes.locale).toEqual(['fr']);
    expect(s.stub.received('PUT', `${USERS}/${ACCOUNT}`)[0].headers.authorization).toBe('Bearer admin-token');
  });

  it('links a participant the desk knows by their e-mail, not creating it again', async () => {
    s.stub.on('GET', '/customers', { json: [{ id: { id: KNOWN } }] });
    const done = await signUp(erin);
    expect(done.body).toEqual({ participant: KNOWN, known: true });
    expect(s.stub.received('POST', '/customers')).toHaveLength(0);
    expect(s.stub.received('GET', USERS).map((r) => r.query.get('q'))).toEqual([`customers:francois-marques/${KNOWN}`, `customer_id:${KNOWN}`]);
    expect(linked()[0]).toContain(`francois-marques/${KNOWN}`);
  });

  it('does not take over a known participant linked to another account', async () => {
    s.stub.on('GET', '/customers', { json: [{ id: { id: KNOWN } }] });
    linkedTo = [{ id: 'kc-other', username: 'other' }];
    const done = await signUp(erin);
    expect([done.status, done.body.detail]).toEqual([409, 'Another account is linked to your participant record: please contact the agency.']);
    expect(linked()).toHaveLength(0);
  });

  it('needs the e-mail confirmed first', async () => {
    const unconfirmed = s.as(ACCOUNT, { email: 'erin@example.test', email_verified: false, given_name: 'Erin', family_name: 'Novak' });
    const done = await signUp(unconfirmed);
    expect([done.status, done.body.detail]).toEqual([403, 'Please confirm your e-mail address first: follow the link we sent you.']);
    expect(s.stub.received('GET', '/customers')).toHaveLength(0);
  });

  it('refuses a linked account', async () => {
    expect((await signUp(s.as('kc-alice', { email: 'alice@example.ch', email_verified: true, customer_id: ALICE }))).status).toBe(409);
    expect(linked()).toHaveLength(0);
  });

  it('refuses an incomplete profile or a missing header', async () => {
    expect((await signUp(erin, { birth: '1992-03-04', gender: 'FEMALE' })).status).toBe(400);
    const future = await signUp(erin, { ...PROFILE, birth: '2999-01-01' });
    expect([future.status, future.body.detail]).toEqual([400, 'The birth date must be in the past.']);
    expect((await request(s.app).post('/api/me/participant').set('Cookie', erin).send(PROFILE)).status).toBe(403);
    expect(s.stub.received('POST', '/customers')).toHaveLength(0);
  });

  it('refuses anonymous visitors', async () => {
    expect((await signUp(undefined)).status).toBe(401);
  });

  it("ends the site's own session on refresh", async () => {
    const refreshed = await request(s.app).post('/api/me/session/refresh').set('Cookie', erin).set('X-PTA-Request', '1');
    expect(refreshed.status).toBe(204);
    expect(String(refreshed.headers['set-cookie'])).toMatch(/Max-Age=0|Expires=Thu, 01 Jan 1970/);
    expect((await request(s.app).post('/api/me/session/refresh').set('Cookie', erin)).status).toBe(403);
  });
});
