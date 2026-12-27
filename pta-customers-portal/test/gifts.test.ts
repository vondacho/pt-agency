import { randomUUID } from 'node:crypto';
import request from 'supertest';
import { afterAll, beforeAll, beforeEach, describe, expect, it } from 'vitest';
import { ALICE, site, type Site } from './setup.ts';

const CARD = randomUUID();

/** The link of a gift. Taking it when registering: signup.test.ts. */
describe('a gift’s link', () => {
  let s: Site;
  beforeAll(async () => { s = await site(); });
  afterAll(() => s.stub.close());
  beforeEach(() => s.stub.reset());
  const post = (path: string, cookie?: string, header = '1', body: object = { token: 'the-token' }) => {
    const r = request(s.app).post(path).set('X-PTA-Request', header);
    return (cookie ? r.set('Cookie', cookie) : r).send(body);
  };

  it('shows anyone who has it what it gives', async () => {
    const item = { article: CARD, name: 'Carte 10', duration: 'P3M', sessions: 10 };
    s.stub.on('POST', '/gifts/lookup', { json: { state: 'SENT', giver: 'Lia', language: 'de', message: 'Bravo', item, expiresAt: '2027-12-01T10:00:00Z' } });
    s.stub.on('GET', `/articles/${CARD}`, { json: { id: { id: CARD }, name: { content: 'Carte 10' }, translations: { de: { name: 'Zehnerkarte' } } } });
    expect((await post('/api/gifts/lookup')).body).toMatchObject({ state: 'SENT', giver: 'Lia', language: 'de', message: 'Bravo',
      item: { name: 'Carte 10', names: { de: 'Zehnerkarte' }, duration: 'P3M', sessions: 10 } });
    s.stub.on('GET', `/articles/${CARD}`, { status: 404, json: {} });
    expect((await post('/api/gifts/lookup')).body.item).toEqual({ name: 'Carte 10', duration: 'P3M', sessions: 10 });

    expect((await post('/api/gifts/lookup', undefined, '')).status).toBe(403);
    expect((await post('/api/gifts/lookup', undefined, '1', {})).status).toBe(400);
    s.stub.on('POST', '/gifts/lookup', { status: 404, json: {} });
    expect((await post('/api/gifts/lookup')).body).toEqual({ state: 'UNKNOWN' });
    s.stub.on('POST', '/gifts/lookup', { status: 500, json: {} });
    expect((await post('/api/gifts/lookup')).status).toBe(502);
  });

  it('is taken by a participant, for themselves', async () => {
    s.stub.on('POST', '/gifts/acceptance', { json: { state: 'USED' } });
    expect((await post('/api/me/gift')).status).toBe(401);
    expect((await post('/api/me/gift', s.as('erin'))).status).toBe(403);
    expect((await post('/api/me/gift', s.alice, '')).status).toBe(403);
    expect(s.stub.received('POST', '/gifts/acceptance')).toHaveLength(0);
    expect((await post('/api/me/gift', s.alice, '1', { token: 'the-token', customer: randomUUID() })).body).toEqual({ gift: 'GIVEN' });
    expect(s.stub.received('POST', '/gifts/acceptance')[0].body).toEqual({ token: 'the-token', customer: ALICE });

    s.stub.on('POST', '/gifts/acceptance', { status: 409, json: { code: 'GiftNotOpen' } });
    expect((await post('/api/me/gift', s.alice)).body).toEqual({ gift: 'REFUSED' });
    s.stub.on('POST', '/gifts/acceptance', { status: 502, json: {} });
    expect((await post('/api/me/gift', s.alice)).body).toEqual({ gift: 'FAILED' });
  });
});

/** What a participant offers to someone, and pays. */
describe('offering a gift', () => {
  const ID = randomUUID();
  const ORDER = randomUUID();
  const PAGE = 'https://checkout.stripe.test/1';
  const gift = (more: object = {}) => ({ id: ID, address: 'friend@example.test', giver: { kind: 'CUSTOMER', id: ALICE, name: 'Alice' }, language: 'fr',
    item: { article: CARD, name: 'Carte 10' }, createdAt: '2026-12-01T10:00:00Z', state: 'UNPAID', mailed: false, resends: 3, ...more });
  let s: Site;
  beforeAll(async () => { s = await site(); });
  afterAll(() => s.stub.close());
  beforeEach(() => s.stub.reset());
  const call = (method: 'get' | 'post' | 'delete', path: string, body?: object, cookie = s.alice) =>
    request(s.app)[method](path).set('Cookie', cookie).set('X-PTA-Request', '1').send(body);

  it('is in their own name, paid before it leaves', async () => {
    s.stub.on('POST', '/gifts', { status: 201, json: gift() });
    s.stub.on('POST', '/checkouts/gifts', { status: 201, json: { id: ORDER, checkoutUrl: PAGE } });
    const body = { address: 'friend@example.test', language: 'fr', message: 'Bravo', article: CARD };
    const done = await call('post', '/api/me/gifts', { ...body, giver: { kind: 'OWNER', id: randomUUID() } });
    expect([done.status, done.body]).toEqual([201, { id: ID, checkoutUrl: PAGE }]);
    expect(s.stub.received('POST', '/gifts')[0].body).toEqual({ ...body, giver: { kind: 'CUSTOMER', id: ALICE } });
    expect(s.stub.received('POST', '/checkouts/gifts')[0].body).toEqual({ gift: ID, giver: ALICE, language: 'fr',
      successUrl: 'http://localhost:8081/shop/payment?order={order}', cancelUrl: 'http://localhost:8081/?gift=unpaid' });
    expect((await call('post', `/api/me/gifts/${ID}/payment`, {})).body).toEqual({ checkoutUrl: PAGE });

    s.stub.on('POST', '/gifts', { status: 429, json: { code: 'GiftLimitReached', detail: 'x' } });
    expect((await call('post', '/api/me/gifts', body)).body).toMatchObject({ status: 429, code: 'GiftLimitReached' });
    s.stub.on('POST', '/gifts', { status: 400, json: { detail: 'should match ^(...)$' } });
    expect((await call('post', '/api/me/gifts', body)).body).toMatchObject({ status: 400, code: 'InvalidAddress' });
  });

  it('is for participants, from the site', async () => {
    expect((await request(s.app).get('/api/me/gifts')).status).toBe(401);
    expect((await call('post', '/api/me/gifts', { address: 'a@example.test', article: CARD }, s.as('erin'))).status).toBe(403);
    expect((await request(s.app).post('/api/me/gifts').set('Cookie', s.alice).send({ address: 'a@example.test', article: CARD })).status).toBe(403);
    expect(s.stub.received('POST', '/gifts')).toHaveLength(0);
  });

  it('is followed, without who used it', async () => {
    s.stub.on('GET', '/gifts', { json: [gift({ state: 'USED', payment: ORDER, customer: randomUUID(), customerName: 'Gina Guest' }), gift()] }, { giver: ALICE });
    s.stub.on('GET', '/orders/gifts', { json: [{ id: ORDER, gift: ID, amount: 12000, currency: 'chf', status: 'ACTIVATED' }] });
    const { body } = await call('get', '/api/me/gifts');
    expect(body[0]).toMatchObject({ state: 'USED', article: 'Carte 10', amount: 12000 });
    expect(JSON.stringify(body)).not.toMatch(/Gina|customer|refundable/);
    s.stub.on('DELETE', `/gifts/${ID}`, { status: 204 });
    expect((await call('delete', `/api/me/gifts/${ID}`)).status).toBe(204);
    s.stub.on('POST', `/gifts/${ID}/resend`, { json: gift({ state: 'SENT', resends: 2 }) });
    expect((await call('post', `/api/me/gifts/${ID}/resend`, { address: 'right@example.test' })).body.resends).toBe(2);
    for (const r of [s.stub.received('DELETE', `/gifts/${ID}`)[0], s.stub.received('POST', `/gifts/${ID}/resend`)[0]]) expect(r.query.get('giver')).toBe(ALICE);
  });
});
