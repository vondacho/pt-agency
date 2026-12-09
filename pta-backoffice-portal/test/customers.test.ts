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
