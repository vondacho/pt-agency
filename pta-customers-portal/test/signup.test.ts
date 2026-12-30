import { randomUUID } from 'node:crypto';
import request from 'supertest';
import { afterAll, beforeAll, beforeEach, describe, expect, it } from 'vitest';
import { ALICE, linkedTo, site, type Site } from './setup.ts';

const ACCOUNT = 'z-erin';
const NEW = randomUUID();
const KNOWN = randomUUID();
const PROFILE = { salutation: 'Ms', birth: '1992-03-04', gender: 'FEMALE', phone: '+41791112233',
  delivery: { streetNo: 'Rue du Lac 3', zip: '1003', city: 'Lausanne', country: 'CH' } };
const METADATA = `/management/v1/users/${ACCOUNT}/metadata/customers.fabien-gerard`;

/** Signing up: the participant's profile, then the account linked to the participant (new or already known). */
describe('signing up', () => {
  let s: Site;
  let erin: string;
  beforeAll(async () => {
    s = await site();
    erin = s.as(ACCOUNT, { email: 'erin@example.test', email_verified: true, given_name: 'Erin', family_name: 'Novak' });
  });
  afterAll(() => s.stub.close());
  let found: unknown[];
  beforeEach(() => {
    s.stub.reset();
    found = [];
    s.stub.on('GET', '/customers', { json: [] });
    s.stub.on('POST', '/customers', { status: 201, json: { id: NEW } });
    s.stub.on('POST', '/oauth/v2/token', { json: { access_token: 'admin-token', expires_in: 3600 } });
    s.stub.on('POST', '/v2/users', () => ({ json: { result: found } }));
    s.stub.on('POST', METADATA, { json: {} });
  });
  const signUp = (cookie: string | undefined, body: unknown = PROFILE) => {
    const r = request(s.app).post('/api/me/participant').set('X-PTA-Request', '1');
    return (cookie ? r.set('Cookie', cookie) : r).send(body as object);
  };
  const linked = () => s.stub.received('POST', METADATA).map((r) => Buffer.from(r.body.value, 'base64').toString());

  it('creates a participant from the account and the profile, then links it', async () => {
    const done = await signUp(erin);
    expect(done.status).toBe(201);
    expect(done.body).toEqual({ participant: NEW, known: false });
    expect(s.stub.received('GET', '/customers')[0].query.get('email')).toBe('eq:erin@example.test');
    expect(s.stub.received('POST', '/customers')[0].body).toMatchObject({ firstName: { content: 'Erin' }, lastName: { content: 'Novak' },
      email: { address: 'erin@example.test' }, birth: { date: '1992-03-04' }, gender: 'FEMALE', delivery: { city: 'Lausanne' },
      phone: { number: '+41791112233' } });
    // this business's link only: the account's metadata customers.fabien-gerard
    expect(linked()).toEqual([NEW]);
    expect(s.stub.received('POST', METADATA)[0].headers.authorization).toBe('Bearer admin-token');
    expect(s.stub.received('POST', '/oauth/v2/token')[0].headers.authorization)
      .toBe(`Basic ${Buffer.from('pta-registration:test-only').toString('base64')}`);
  });

  it('does not blame their details when the identity provider refuses the site', async () => {
    s.stub.on('POST', METADATA, { status: 400, json: {} });
    const refused = await signUp(erin);
    expect([refused.status, refused.body.detail]).toEqual([502, 'Signing up is temporarily unavailable. Please try again later.']);
  });

  it('links a participant the desk knows by their e-mail, not creating it again', async () => {
    s.stub.on('GET', '/customers', { json: [{ id: { id: KNOWN } }] });
    const done = await signUp(erin);
    expect(done.body).toEqual({ participant: KNOWN, known: true });
    expect(s.stub.received('POST', '/customers')).toHaveLength(0);
    expect(s.stub.received('POST', '/v2/users')[0].body.queries[0].andQuery.queries).toEqual([
      { metadataKeyFilter: { key: 'customers.fabien-gerard', method: 'TEXT_FILTER_METHOD_EQUALS' } },
      { metadataValueFilter: { value: Buffer.from(KNOWN).toString('base64'), method: 'BYTE_FILTER_METHOD_EQUALS' } },
    ]);
    expect(linked()).toEqual([KNOWN]);
  });

  it('does not take over a known participant linked to another account', async () => {
    s.stub.on('GET', '/customers', { json: [{ id: { id: KNOWN } }] });
    found = [{ userId: 'z-other', username: 'other' }];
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
    expect((await signUp(s.as('z-alice', { email: 'alice@example.ch', email_verified: true, ...linkedTo({ 'fabien-gerard': ALICE }) }))).status).toBe(409);
    expect(linked()).toHaveLength(0);
  });

  it('signs up anew who was forgotten since they left, the old link replaced', async () => {
    const back = s.as(ACCOUNT, { email: 'erin@example.test', email_verified: true, given_name: 'Erin', family_name: 'Novak', ...linkedTo({ 'fabien-gerard': ALICE }) });
    s.stub.on('GET', `/customers/${ALICE}`, { json: { closing: { by: 'CLIENT' } } });
    expect((await signUp(back)).status).toBe(409);
    s.stub.on('GET', `/customers/${ALICE}`, { json: { closing: { by: 'CLIENT', erased: true } } });
    expect((await signUp(back)).body).toEqual({ participant: NEW, known: false });
    expect(linked()).toEqual([NEW]);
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

  it('gives a gift too, to a new participant or one known already', async () => {
    s.stub.on('POST', '/gifts/acceptance', { json: { state: 'USED' } });
    const accepted = () => s.stub.received('POST', '/gifts/acceptance').map((r) => r.body);
    expect((await signUp(erin, { ...PROFILE, gift: 'the-gift' })).body).toEqual({ participant: NEW, known: false, gift: 'GIVEN' });
    s.stub.on('GET', '/customers', { json: [{ id: { id: KNOWN } }] });
    s.stub.on('POST', '/invitations/acceptance', { status: 409, json: {} });
    const both = await signUp(erin, { ...PROFILE, gift: 'the-gift', invitation: { token: 'the-token', session: randomUUID() } });
    expect(both.body).toEqual({ participant: KNOWN, known: true, invitation: 'REFUSED', gift: 'GIVEN' });
    expect(accepted()).toEqual([{ token: 'the-gift', customer: NEW }, { token: 'the-gift', customer: KNOWN }]);
  });

  describe('with an invitation', () => {
    const ZUMBA = randomUUID();
    const invitation = { token: 'the-token', session: ZUMBA };
    const accepted = () => s.stub.received('POST', '/invitations/acceptance').map((r) => r.body);

    it('gives a new participant their free pass', async () => {
      s.stub.on('POST', '/invitations/acceptance', { json: { state: 'USED', passGiven: true } });
      const done = await signUp(erin, { ...PROFILE, invitation });
      expect([done.status, done.body]).toEqual([201, { participant: NEW, known: false, invitation: 'GIVEN' }]);
      expect(accepted()).toEqual([{ token: 'the-token', customer: NEW, session: ZUMBA, registering: true }]);
    });

    it('is not for a participant known already, unless they were just created', async () => {
      s.stub.on('GET', '/customers', { json: [{ id: { id: KNOWN } }] });
      s.stub.on('POST', '/invitations/acceptance', { status: 409, json: { code: 'InvitationForNewClients' } });
      const done = await signUp(erin, { ...PROFILE, invitation });
      expect([done.status, done.body]).toEqual([201, { participant: KNOWN, known: true, invitation: 'REFUSED' }]);
      expect(accepted()).toEqual([{ token: 'the-token', customer: KNOWN, session: ZUMBA, registering: false }]);
    });

    it('registers all the same when the pass cannot be given yet, asked again later', async () => {
      s.stub.on('POST', '/invitations/acceptance', { status: 502, json: {} });
      const done = await signUp(erin, { ...PROFILE, invitation });
      expect([done.status, done.body.invitation]).toEqual([201, 'FAILED']);
      expect(linked()).toEqual([NEW]);
      expect(accepted()).toHaveLength(2);

      s.stub.on('POST', '/invitations/acceptance', { json: { state: 'USED', passGiven: true } });
      const again = (cookie: string) => request(s.app).post('/api/me/invitation').set('Cookie', cookie).set('X-PTA-Request', '1')
        .send({ ...invitation, customer: KNOWN });
      expect((await again(erin)).status).toBe(403);
      expect((await again(s.alice)).body).toEqual({ invitation: 'GIVEN' });
      expect(accepted()[2]).toEqual({ token: 'the-token', customer: ALICE, session: ZUMBA, registering: false });
    });

    it('needs the free session chosen', async () => {
      expect((await signUp(erin, { ...PROFILE, invitation: { token: 'the-token' } })).status).toBe(400);
      expect(s.stub.received('POST', '/customers')).toHaveLength(0);
    });

    it('shows anyone with the link what it offers', async () => {
      const lookUp = (header = '1') => request(s.app).post('/api/invitations/lookup').set('X-PTA-Request', header).send({ token: 'the-token' });
      s.stub.on('POST', '/invitations/lookup', { json: { state: 'SENT', inviter: 'Lia', language: 'de', sessions: [ZUMBA] } });
      s.stub.on('GET', '/articles', { json: [{ id: { id: randomUUID() }, name: { content: 'Yoga' } },
        { id: { id: ZUMBA }, name: { content: 'Zumba' }, translations: { fr: { name: 'Zumba fr' } } }] });
      expect((await lookUp()).body).toMatchObject({ state: 'SENT', inviter: 'Lia', language: 'de', sessions: [{ id: ZUMBA, name: 'Zumba' }] });
      expect((await lookUp('')).status).toBe(403);
      s.stub.on('POST', '/invitations/lookup', { status: 404, json: {} });
      expect((await lookUp()).body).toEqual({ state: 'UNKNOWN', sessions: [] });
      s.stub.on('POST', '/invitations/lookup', { status: 500, json: {} });
      expect((await lookUp()).status).toBe(502);
    });
  });
});
