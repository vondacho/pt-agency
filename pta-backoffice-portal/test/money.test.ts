import request from 'supertest';
import { afterAll, beforeAll, beforeEach, describe, expect, it } from 'vitest';
import { backOffice } from './setup.ts';

const LATIN = '73000000-0000-0000-0000-000000000011';
let bo: Awaited<ReturnType<typeof backOffice>>;
let francois: string;
let dana: string;
beforeAll(async () => {
  bo = await backOffice();
  francois = bo.as('francois', { 'francois-marques': ['owner'] }, { email: 'francois@example.ch' });
  dana = bo.as('dana', { 'francois-marques': ['staff'] });
});
afterAll(() => bo.stub.close());
beforeEach(() => {
  bo.stub.reset();
  bo.stub.on('GET', '/tenants/francois-marques', { json: { id: 'francois-marques', name: 'François Marques', currency: 'EUR' } });
  bo.stub.on('GET', '/tenants/luisa-castaneda', { json: { id: 'luisa-castaneda', name: 'Luisa Castañeda', currency: 'CHF' } });
});
const send = (method: 'post' | 'put', path: string, cookie: string) =>
  request(bo.app)[method](path).set('Cookie', cookie).set('X-PTA-Request', '1');

/** The business's online payments: its Stripe account's state, and the way to Stripe's onboarding. */
describe('payments', () => {
  it("tells the account's state", async () => {
    bo.stub.on('GET', '/payments/account', { json: {
      mode: 'NONE', account: 'acct_1', chargesEnabled: false, detailsSubmitted: true, payoutsEnabled: false, currency: 'eur' } });
    const res = await request(bo.app).get('/api/payments').set('Cookie', francois);
    expect(res.status).toBe(200);
    expect(res.body).toMatchObject({ mode: 'NONE', detailsSubmitted: true, currency: 'eur' });
  });

  it("comes back from Stripe's onboarding to the payments page", async () => {
    bo.stub.on('POST', '/payments/account/onboarding', { json: { url: 'https://connect.stripe.test/setup/s/x' } });
    const res = await send('post', '/api/payments/onboarding', francois).send({ country: 'PT' });
    expect(res.status).toBe(200);
    expect(res.body.url).toBe('https://connect.stripe.test/setup/s/x');
    expect(bo.stub.received('POST', '/payments/account/onboarding')[0].body).toEqual({
      email: 'francois@example.ch', country: 'PT', returnUrl: 'https://office.test/payments?from=stripe',
      refreshUrl: 'https://office.test/payments?expired=1',
    });
  });

  it('tells why it cannot be set up', async () => {
    bo.stub.on('POST', '/payments/account/onboarding', { status: 409, type: 'application/problem+json', body: JSON.stringify({
      status: 409, detail: "Payments of francois-marques go to the platform's own Stripe account: there is nothing to connect." }) });
    const res = await send('post', '/api/payments/onboarding', francois).send({});
    expect(res.status).toBe(409);
    expect(res.body.detail).toContain('nothing to connect');
  });

  it('lets only the owner set up where the money goes', async () => {
    bo.stub.on('GET', '/payments/account', { json: { mode: 'NONE' } });
    expect((await request(bo.app).get('/api/payments').set('Cookie', dana)).status).toBe(200);
    expect((await send('post', '/api/payments/onboarding', dana).send({})).status).toBe(403);
    expect(bo.stub.received('POST', '/payments/account/onboarding')).toHaveLength(0);
  });
});

/** François' business in the marketplace: its owner sells and buys packs. */
describe('the marketplace', () => {
  it("lets the owner write a pack priced in the business's currency", async () => {
    bo.stub.on('POST', '/packs', { status: 201, json: { id: 'p1' } });
    expect((await send('post', '/api/marketplace/packs', francois)
      .send({ title: { en: 'Strength' }, price: 29, currency: 'XXX', seller: 'someone' })).status).toBe(201);
    const sent = bo.stub.received('POST', '/packs')[0];
    expect(sent.headers['x-pta-tenant']).toBe('francois-marques');
    expect(sent.body.seller).toBeUndefined();
    expect(sent.body.currency).toBe('EUR');
  });

  it("lets the owner buy another business's pack, paid to the seller", async () => {
    bo.stub.on('GET', '/marketplace/packs', { json: [
      { id: LATIN, seller: 'luisa-castaneda', title: { en: 'Latin cardio' }, price: 19, currency: 'CHF' }] });
    const offers = await request(bo.app).get('/api/marketplace/offers').set('Cookie', francois);
    expect(offers.body.map((o: any) => o.sellerName)).toEqual(['Luisa Castañeda']);
    bo.stub.on('GET', `/platform/packs/${LATIN}`, { json: { id: LATIN, seller: 'luisa-castaneda' } });
    bo.stub.on('POST', '/checkouts/licences', { status: 201, json: {
      id: 'b1000000-0000-0000-0000-000000000001', status: 'PENDING', checkoutUrl: 'https://checkout.stripe.test/c/pay/cs_1' } });
    const buy = await send('post', `/api/marketplace/offers/${LATIN}/buy?language=fr`, francois);
    expect(buy.status).toBe(200);
    expect(buy.body.url).toBe('https://checkout.stripe.test/c/pay/cs_1');
    const checkout = bo.stub.received('POST', '/checkouts/licences')[0];
    expect(checkout.headers['x-pta-tenant']).toBe('luisa-castaneda');
    expect(checkout.body).toEqual({
      buyer: 'francois-marques', pack: LATIN, email: 'francois@example.ch',
      successUrl: 'https://office.test/marketplace?order={order}&seller=luisa-castaneda',
      cancelUrl: 'https://office.test/marketplace?cancelled=1', language: 'fr',
    });
    bo.stub.on('GET', '/orders/b1000000-0000-0000-0000-000000000001', { json: {
      id: 'b1000000-0000-0000-0000-000000000001', status: 'ACTIVATED', articleName: 'Latin cardio', customer: 'x', checkoutUrl: null } });
    const order = await request(bo.app).get('/api/marketplace/orders/b1000000-0000-0000-0000-000000000001?seller=luisa-castaneda')
      .set('Cookie', francois);
    expect(order.status).toBe(200);
    expect(order.body.status).toBe('ACTIVATED');
    expect(order.body.customer).toBeUndefined();
    const asked = bo.stub.received('GET', '/orders/b1000000-0000-0000-0000-000000000001')[0];
    expect(asked.query.get('buyer')).toBe('francois-marques');
    expect(asked.headers['x-pta-tenant']).toBe('luisa-castaneda');
  });

  it('says when a seller has no online payments', async () => {
    bo.stub.on('GET', `/platform/packs/${LATIN}`, { json: { id: LATIN, seller: 'luisa-castaneda' } });
    bo.stub.on('POST', '/checkouts/licences', { status: 503, type: 'application/problem+json',
      body: JSON.stringify({ status: 503, code: 'PaymentsNotConnected' }) });
    const res = await send('post', `/api/marketplace/offers/${LATIN}/buy`, francois);
    expect(res.status).toBe(503);
    expect(res.body.detail).toBe('This seller cannot take payments online yet.');
  });

  it("is the owner's", async () => {
    expect((await request(bo.app).get('/api/marketplace/packs').set('Cookie', dana)).status).toBe(403);
    expect((await request(bo.app).get('/api/marketplace/offers').set('Cookie', dana)).status).toBe(403);
  });
});
