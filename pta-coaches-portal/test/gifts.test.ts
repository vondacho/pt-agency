import request from 'supertest';
import { afterAll, beforeAll, beforeEach, describe, expect, it } from 'vitest';
import { LEA, workspace, type Workspace } from './setup.ts';

const ID = '90000000-0000-0000-0000-000000000003';
const ORDER = '70000000-0000-0000-0000-000000000003';
const CARD = '50000000-0000-0000-0000-000000000004';
const PAGE = 'https://checkout.stripe.test/1';
const GIFT = { id: ID, address: 'guest@example.test', giver: { kind: 'COACH', id: LEA, name: 'Léa' }, language: 'fr', item: { article: CARD, name: 'Carte 10' },
  createdAt: '2026-12-01T10:00:00Z', expiresAt: '2027-12-01T10:00:00Z', state: 'SENT', mailed: true, resends: 3, payment: ORDER, customer: 'c', customerName: 'Gina Guest' };
let ws: Workspace;
let lea: string;
beforeAll(async () => {
  ws = await workspace();
  lea = ws.as(LEA, { 'lucia-nunez': ['coach'] }, { given_name: 'Léa', email: 'lea@example.test' });
});
afterAll(() => ws.stub.close());
beforeEach(() => ws.stub.reset());
const call = (method: 'get' | 'post' | 'delete', path: string, body?: object, cookie = lea) =>
  request(ws.app)[method](path).set('Cookie', cookie).set('X-PTA-Request', '1').send(body);

describe('gifts', () => {
  it('are offered in the coach’s own name, then paid', async () => {
    ws.stub.on('POST', '/gifts', { status: 201, json: { ...GIFT, state: 'UNPAID' } });
    ws.stub.on('POST', '/checkouts/gifts', { status: 201, json: { id: ORDER, checkoutUrl: PAGE } });
    const done = await call('post', '/api/gifts', { address: ' guest@example.test ', language: 'fr', message: 'Bravo', article: CARD, giver: { kind: 'OWNER', id: 'x' } });
    expect([done.status, done.body]).toEqual([201, { id: ID, checkoutUrl: PAGE }]);
    const [sent] = ws.stub.received('POST', '/gifts');
    expect(sent.body).toEqual({ address: 'guest@example.test', language: 'fr', message: 'Bravo', article: CARD, giver: { kind: 'COACH', id: LEA, name: 'Léa' } });
    expect(sent.headers['x-pta-tenant']).toBe('lucia-nunez');
    expect(ws.stub.received('POST', '/checkouts/gifts')[0].body).toEqual({ gift: ID, giver: LEA, email: 'lea@example.test', language: 'fr',
      successUrl: 'http://localhost:8087/gifts?order={order}', cancelUrl: 'http://localhost:8087/gifts?cancelled=1' });
    expect((await call('post', `/api/gifts/${ID}/payment`, { language: 'de' })).body).toEqual({ checkoutUrl: PAGE });
  });

  it('are theirs only, among what has a price', async () => {
    const article = (name: string, tags: string[], more = {}) => ({ id: { id: CARD }, name: { content: name }, price: { value: 120 }, profile: tags.map((n) => ({ name: n })), ...more });
    ws.stub.on('GET', '/gifts/availability', { json: {} });
    ws.stub.on('GET', '/checkouts/availability', { json: { available: true } });
    ws.stub.on('GET', '/articles', { json: [article('Carte 10', ['PASS']), article('Trial', ['PASS', 'TRIAL']), article('Free', ['PASS'], { price: null }),
      article('Programme', ['PASS', 'PROGRAM']), article('For businesses', ['PASS'], { market: { clients: false } })] });
    ws.stub.on('GET', '/gifts', { json: [GIFT] }, { giver: LEA });
    ws.stub.on('GET', '/orders/gifts', { json: [{ id: ORDER, gift: ID, amount: 12000, currency: 'chf', status: 'ACTIVATED' }, { id: 'o', gift: 'someone-elses', amount: 1, status: 'PAID' }] });
    const { body } = await call('get', '/api/gifts?giver=someone-else');
    expect(body).toMatchObject({ articles: [{ id: CARD, name: 'Carte 10', price: 120 }], offered: [{ id: ID, state: 'SENT', amount: 12000, article: 'Carte 10' }] });
    expect(body.obstacle).toBeUndefined();
    expect(JSON.stringify(body)).not.toMatch(/Gina|refundable|someone/);
    ws.stub.on('GET', '/checkouts/availability', { status: 500 });
    expect((await call('get', '/api/gifts')).body.obstacle).toBe('PAYMENT_UNAVAILABLE');
    ws.stub.on('GET', '/checkouts/availability', { json: { available: false } });
    expect((await call('get', '/api/gifts')).body.obstacle).toBe('NO_PAYMENT');
  });

  it('still show when the shop does not answer', async () => {
    ws.stub.on('GET', '/gifts/availability', { json: {} });
    ws.stub.on('GET', '/checkouts/availability', { json: { available: true } });
    ws.stub.on('GET', '/articles', { status: 503 });
    ws.stub.on('GET', '/gifts', { json: [GIFT] });
    ws.stub.on('GET', '/orders/gifts', { json: [] });
    const { status, body } = await call('get', '/api/gifts');
    expect([status, body.articles ?? null, body.offered.length]).toEqual([200, null, 1]);
  });

  it('say by a code why they are refused', async () => {
    ws.stub.on('POST', `/gifts/${ID}/resend`, { status: 502, json: { code: 'GiftNotSent', detail: 'Later.' } });
    const { status, body } = await call('post', `/api/gifts/${ID}/resend`, { address: 'right@example.test' });
    expect([status, body.code]).toEqual([502, 'GiftNotSent']);
  });

  it('are followed, sent again and cancelled by who offers them', async () => {
    ws.stub.on('GET', `/orders/${ORDER}`, { json: { id: ORDER, status: 'ACTIVATED', customer: 'x' } }, { account: LEA });
    expect((await call('get', `/api/gifts/payments/${ORDER}`)).body).toEqual({ status: 'ACTIVATED' });
    ws.stub.on('POST', `/gifts/${ID}/resend`, { json: GIFT });
    await call('post', `/api/gifts/${ID}/resend`, { address: 'right@example.test' });
    ws.stub.on('DELETE', `/gifts/${ID}`, { status: 204 });
    expect((await call('delete', `/api/gifts/${ID}`)).status).toBe(204);
    for (const r of [ws.stub.received('POST', `/gifts/${ID}/resend`)[0], ws.stub.received('DELETE', `/gifts/${ID}`)[0]]) expect(r.query.get('giver')).toBe(LEA);
  });

  it('are the business’s coaches’ only', async () => {
    const other = ws.as(LEA, { 'fabien-gerard': ['coach'] });
    expect((await call('post', '/api/gifts', { address: 'a@example.test', article: CARD }, other)).status).toBe(403);
    expect((await request(ws.app).post('/api/gifts').set('Cookie', lea).send({ address: 'a@example.test', article: CARD })).status).toBe(403);
    expect(ws.stub.received('POST', '/gifts')).toHaveLength(0);
  });
});
