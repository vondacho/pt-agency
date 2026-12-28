import { randomUUID } from 'node:crypto';
import request from 'supertest';
import { afterAll, beforeAll, beforeEach, describe, expect, it } from 'vitest';
import { plusDays, today } from '@pta/portal-kit';
import { tenantJson } from '@pta/portal-kit/testing';
import { ALICE, site, type Site } from './setup.ts';

const MONTHLY = randomUUID();
const SPA = { 'X-PTA-Request': '1' };
const order = (id: string, status: string) => ({
  id, customer: ALICE, article: MONTHLY, articleName: 'Monthly group pass', amount: 13900, currency: 'chf', startDate: today(), status,
  checkoutUrl: status === 'PENDING' ? 'https://checkout.stripe.test/c/pay/cs_1' : null, createdAt: new Date().toISOString(),
  paidAt: status === 'PENDING' ? null : new Date().toISOString(),
});

/** Paying online for the signed-in participant: identified by the token, sent back to the shop. */
describe('paying online', () => {
  let s: Site;
  beforeAll(async () => { s = await site(); });
  afterAll(() => s.stub.close());
  beforeEach(() => s.stub.reset());

  it('lets a participant pay for themselves and come back to the shop', async () => {
    const id = randomUUID();
    s.stub.on('POST', '/checkouts', { status: 201, json: order(id, 'PENDING') });
    const start = plusDays(today(), 2);
    const paid = await request(s.app).post('/api/me/payments').set('Cookie', s.alice).set(SPA)
      .send({ articleId: MONTHLY, startDate: start, language: 'pt' });
    expect(paid.status).toBe(201);
    expect(paid.body).toEqual({ id, checkoutUrl: 'https://checkout.stripe.test/c/pay/cs_1' });
    const sent = s.stub.received('POST', '/checkouts')[0];
    expect(sent.body).toEqual({ customer: ALICE, article: MONTHLY, startDate: start, language: 'pt',
      successUrl: 'http://localhost:8081/shop/payment?order={order}', cancelUrl: 'http://localhost:8081/shop?payment=cancelled' });
    expect(sent.headers['x-pta-tenant']).toBe('fabien-gerard');
  });

  it('needs the request header, and a participant', async () => {
    expect((await request(s.app).post('/api/me/payments').set('Cookie', s.alice).send({ articleId: MONTHLY })).status).toBe(403);
    expect((await request(s.app).post('/api/me/payments').set(SPA).send({ articleId: MONTHLY })).status).toBe(401);
    expect(s.stub.received('POST', '/checkouts')).toHaveLength(0);
  });

  it('explains refusals', async () => {
    const detail = 'You already hold Monthly group pass until 23 Dec 2026: choose a start after that day.';
    s.stub.on('POST', '/checkouts', { status: 409, type: 'application/problem+json', json: { code: 'AlreadyHeld', detail } });
    const held = await request(s.app).post('/api/me/payments').set('Cookie', s.alice).set(SPA).send({ articleId: MONTHLY });
    expect([held.status, held.body.code, held.body.detail]).toEqual([409, 'AlreadyHeld', detail]);
    s.stub.on('POST', '/checkouts', { status: 503 });
    const down = await request(s.app).post('/api/me/payments').set('Cookie', s.alice).set(SPA).send({ articleId: MONTHLY });
    expect([down.status, down.body.code, down.body.detail]).toEqual([502, 'PaymentUnavailable', 'Online payment is temporarily unavailable. You can still request it.']);
  });

  it('follows a payment and lists the settled ones', async () => {
    const paid = randomUUID();
    s.stub.on('GET', `/orders/${paid}`, { json: order(paid, 'ACTIVATED') }, { customer: ALICE });
    const one = await request(s.app).get(`/api/me/payments/${paid}`).set('Cookie', s.alice);
    expect(one.body).toMatchObject({ status: 'ACTIVATED', name: 'Monthly group pass', amount: 13900 });
    expect((await request(s.app).get(`/api/me/payments/${randomUUID()}`).set('Cookie', s.alice)).status).toBe(404);
    s.stub.on('GET', `/customers/${ALICE}/orders`, { json: [order(paid, 'ACTIVATED'), order(randomUUID(), 'EXPIRED'), order(randomUUID(), 'PENDING'),
      { ...order(randomUUID(), 'PAID'), refunding: true }] });
    expect(one.body.refunding).toBe(false);
    const all = await request(s.app).get('/api/me/payments').set('Cookie', s.alice);
    expect(all.body.map((p: any) => [p.status, p.refunding])).toEqual([['ACTIVATED', false], ['PAID', true]]);
  });

  it('tells the shop whether it can take payments online', async () => {
    const fresh = await site({ invoicingUrl: 'http://127.0.0.1:1' });
    try {
      expect((await request(fresh.app).get('/api/catalogue/payment')).body).toEqual({ online: false });
    } finally {
      await fresh.stub.close();
    }
    s.stub.on('GET', '/checkouts/availability', { json: { available: true } });
    expect((await request(s.app).get('/api/catalogue/payment')).body).toEqual({ online: true });
  });

  it("tells each business's shop its own answer, remembered", async () => {
    const both = await site({ tenant: undefined });
    try {
      for (const business of ['paid', 'unpaid']) {
        both.stub.on('GET', `/tenants/by-host/${business}.example`, { json: tenantJson(business, business) });
        both.stub.on('GET', `/tenants/${business}/assets`, { json: [] });
      }
      both.stub.on('GET', '/checkouts/availability', (r) => ({ json: { available: r.headers['x-pta-tenant'] === 'paid' } }));
      const online = async (business: string) =>
        (await request(both.app).get('/api/catalogue/payment').set('Host', `${business}.example`)).body.online;
      expect([await online('paid'), await online('unpaid'), await online('paid'), await online('unpaid')]).toEqual([true, false, true, false]);
      expect(both.stub.received('GET', '/checkouts/availability').map((r) => r.headers['x-pta-tenant'])).toEqual(['paid', 'unpaid']);
    } finally {
      await both.stub.close();
    }
  });
});
