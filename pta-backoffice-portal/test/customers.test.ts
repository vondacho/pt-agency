import { plusDays, today } from '@pta/portal-kit';
import request from 'supertest';
import { afterAll, beforeAll, beforeEach, describe, expect, it } from 'vitest';
import { backOffice } from './setup.ts';

const ALICE = '20000000-0000-0000-0000-00000000000a';
const BOB = '20000000-0000-0000-0000-00000000000b';
const PASS = '50000000-0000-0000-0000-000000000001';
const REQUEST = '80000000-0000-0000-0000-000000000001';
let bo: Awaited<ReturnType<typeof backOffice>>;
let dana: string;
beforeAll(async () => {
  bo = await backOffice();
  dana = bo.as('dana', { 'francois-marques': ['staff'] });
});
afterAll(() => bo.stub.close());

function customer(id: string, first: string, last: string, email: string, city: string) {
  return {
    id: { id }, salutation: 'Ms', firstName: { content: first }, lastName: { content: last }, birth: { date: '1990-04-12' },
    gender: 'FEMALE', delivery: { streetNo: 'Rue du Lac 12', zip: '1003', city, country: 'CH' }, email: { address: email },
    phone: { number: '+41791234567' },
  };
}
beforeEach(() => {
  bo.stub.reset();
  bo.stub.on('GET', '/customers', { json: [
    customer(BOB, 'Bob', 'Keller', 'bob@example.ch', 'Zurich'), customer(ALICE, 'Alice', 'Martin', 'alice@example.ch', 'Lausanne')] });
  bo.stub.on('GET', '/articles', { json: [{ id: { id: PASS }, name: { content: 'Unlimited pass' } }] });
});
const get = (path: string) => request(bo.app).get(path).set('Cookie', dana);

describe('the customers', () => {
  it('are listed by name and found by part of their name or e-mail', async () => {
    expect((await get('/api/customers')).body.map((c: any) => c.lastName)).toEqual(['Keller', 'Martin']);
    expect((await get('/api/customers?q=mart')).body.map((c: any) => c.firstName)).toEqual(['Alice']);
    expect((await get('/api/customers?q=BOB@')).body.map((c: any) => c.city)).toEqual(['Zurich']);
    expect((await get('/api/customers?q=nobody')).body).toEqual([]);
  });

  it('come with their subscriptions and requests named', async () => {
    const day = today();
    bo.stub.on('GET', `/customers/${ALICE}`, { json: customer(ALICE, 'Alice', 'Martin', 'alice@example.ch', 'Lausanne') });
    bo.stub.on('GET', `/customers/${ALICE}/subscriptions`, { json: [{ id: { id: '40000000-0000-0000-0000-000000000001' },
      articleId: { id: PASS }, validity: { from: plusDays(day, -30), to: plusDays(day, 335) }, credits: 0 }] });
    bo.stub.on('GET', `/customers/${ALICE}/subscription-requests`, { json: [
      { id: REQUEST, articleId: PASS, requestedAt: '2026-11-01T10:00:00Z', status: 'CONFIRMED' }] });
    const res = await get(`/api/customers/${ALICE}`);
    expect(res.status).toBe(200);
    expect(res.body).toMatchObject({ firstName: 'Alice', delivery: { city: 'Lausanne' },
      subscriptions: [{ articleName: 'Unlimited pass', active: true }], requests: [{ articleName: 'Unlimited pass', status: 'CONFIRMED' }] });
  });

  it('are given a free pass by the owner only', async () => {
    const SESSION = '10000000-0000-0000-0000-000000000003';
    const path = `/customers/${ALICE}/free-passes`;
    bo.stub.on('POST', path, { status: 201, json: { id: { id: '40000000-0000-0000-0000-000000000009' }, articleId: { id: SESSION },
      validity: { from: '2026-12-27', to: '2027-01-26' }, quota: { min: 0, max: 1 }, credits: 1, offered: true } });
    const offer = (cookie: string, body: object) => request(bo.app).post(`/api${path}`).set('Cookie', cookie).set('X-PTA-Request', '1').send(body);
    expect((await offer(dana, { articleId: SESSION })).status).toBe(403);
    expect(bo.stub.received('POST', path)).toHaveLength(0);
    const owner = bo.as('francois', { 'francois-marques': ['staff', 'owner'] });
    expect((await offer(owner, {})).status).toBe(400);
    const given = await offer(owner, { articleId: SESSION });
    expect([given.status, given.body]).toEqual([201, { id: '40000000-0000-0000-0000-000000000009', articleId: SESSION, from: '2026-12-27', to: '2027-01-26' }]);
    bo.stub.on('POST', path, { status: 409, json: { code: 'FreePassAlreadyHeld', detail: 'This customer still has an unused free pass for this session.' } });
    const again = await offer(owner, { articleId: SESSION });
    expect([again.status, again.body.detail]).toEqual([409, 'This customer still has an unused free pass for this session.']);
  });

  it('show a free pass, over once used', async () => {
    const day = today();
    const pass = (n: number, credits: number) => ({ id: { id: `40000000-0000-0000-0000-00000000000${n}` }, articleId: { id: PASS },
      validity: { from: plusDays(day, -n), to: plusDays(day, 20) }, quota: { min: 0, max: 1 }, credits, offered: true });
    bo.stub.on('GET', `/customers/${ALICE}`, { json: customer(ALICE, 'Alice', 'Martin', 'alice@example.ch', 'Lausanne') });
    bo.stub.on('GET', `/customers/${ALICE}/subscriptions`, { json: [pass(1, 1), pass(2, 0)] });
    bo.stub.on('GET', `/customers/${ALICE}/subscription-requests`, { json: [] });
    // pre-booked with the first one
    bo.stub.on('GET', `/participants/${ALICE}/reserved-subscriptions`, { json: ['40000000-0000-0000-0000-000000000001'] });
    expect((await get(`/api/customers/${ALICE}`)).body.subscriptions.map((s: any) => s.reserved)).toEqual([true, false]);
    bo.stub.on('GET', `/participants/${ALICE}/reserved-subscriptions`, { status: 503 });
    expect((await get(`/api/customers/${ALICE}`)).body.subscriptions)
      .toMatchObject([{ offered: true, active: true, credits: 1 }, { offered: true, active: false, credits: 0 }]);
  });

  it('are a 404 when unknown', async () => {
    bo.stub.on('GET', `/customers/${BOB}`, { status: 404 });
    expect((await get(`/api/customers/${BOB}`)).status).toBe(404);
  });

  it('have their pending requests listed with their article, and confirmed', async () => {
    bo.stub.on('GET', '/subscription-requests', { json: [{ id: REQUEST, articleId: PASS, requestedAt: '2026-11-27T09:00:00Z',
      status: 'PENDING', customerId: BOB, firstName: 'Bob', lastName: 'Keller', email: 'bob@example.ch' }] });
    bo.stub.on('POST', `/customers/${BOB}/subscription-requests/${REQUEST}/confirmation`, { json: { id: REQUEST, status: 'CONFIRMED' } });
    const pending = await get('/api/subscription-requests');
    expect(pending.body[0]).toMatchObject({ customerName: 'Bob Keller', articleName: 'Unlimited pass', email: 'bob@example.ch' });
    const from = plusDays(today(), 1);
    const res = await request(bo.app).post(`/api/subscription-requests/${BOB}/${REQUEST}/confirmation?from=${from}`)
      .set('Cookie', dana).set('X-PTA-Request', '1');
    expect(res.status).toBe(200);
    expect(res.body.status).toBe('CONFIRMED');
    expect(bo.stub.received('POST', `/customers/${BOB}/subscription-requests/${REQUEST}/confirmation`)[0].query.get('from')).toBe(from);
  });
});

describe('the products paid online', () => {
  const ORDER = '90000000-0000-0000-0000-000000000001';
  const order = { id: ORDER, customer: BOB, article: PASS, articleName: 'Steel bottle', amount: 2400, currency: 'chf', status: 'ACTIVATED',
    product: true, paidAt: '2026-12-27T09:00:00Z' };

  it('are listed with who comes to collect them, then handed over', async () => {
    bo.stub.on('GET', '/orders/to-collect', { json: [order] });
    bo.stub.on('POST', `/orders/${ORDER}/hand-over`, { json: { ...order, handedOverAt: '2026-12-27T10:00:00Z' } });
    expect((await get('/api/orders/to-collect')).body).toEqual([{ id: ORDER, customerId: BOB, customerName: 'Bob Keller',
      email: 'bob@example.ch', articleName: 'Steel bottle', amount: 2400, currency: 'chf', paidAt: '2026-12-27T09:00:00Z' }]);
    const handOver = () => request(bo.app).post(`/api/orders/${ORDER}/hand-over`).set('Cookie', dana);
    expect((await handOver()).status).toBe(403); // not from the SPA
    expect((await handOver().set('X-PTA-Request', '1')).status).toBe(204);
    expect(bo.stub.received('POST', `/orders/${ORDER}/hand-over`)).toHaveLength(1);
  });

  it('are handed over to other businesses too', async () => {
    bo.stub.on('GET', '/tenants/luisa-castaneda', { json: { id: 'luisa-castaneda', name: 'Luisa Castañeda' } });
    bo.stub.on('GET', '/orders/to-collect', { json: [{ ...order, customer: PASS, buyer: 'luisa-castaneda' }] });
    expect((await get('/api/orders/to-collect')).body).toEqual([{ id: ORDER, customerName: 'Luisa Castañeda',
      articleName: 'Steel bottle', amount: 2400, currency: 'chf', paidAt: '2026-12-27T09:00:00Z' }]);
  });

  it('are still listed without the customers', async () => {
    bo.stub.on('GET', '/orders/to-collect', { json: [order] });
    bo.stub.on('GET', '/customers', { status: 503 });
    expect((await get('/api/orders/to-collect')).body).toMatchObject([{ articleName: 'Steel bottle' }]);
  });
});
