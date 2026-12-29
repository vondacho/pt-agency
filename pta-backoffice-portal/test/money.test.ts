import request from 'supertest';
import { afterAll, beforeAll, beforeEach, describe, expect, it } from 'vitest';
import { backOffice } from './setup.ts';

const LATIN = '73000000-0000-0000-0000-000000000011';
let bo: Awaited<ReturnType<typeof backOffice>>;
let fabien: string;
let dana: string;
beforeAll(async () => {
  bo = await backOffice();
  fabien = bo.as('fabien', { 'fabien-gerard': ['owner'] }, { email: 'fabien@example.ch' });
  dana = bo.as('dana', { 'fabien-gerard': ['staff'] });
});
afterAll(() => bo.stub.close());
beforeEach(() => {
  bo.stub.reset();
  bo.stub.on('GET', '/tenants/fabien-gerard', { json: { id: 'fabien-gerard', name: 'Fabien Gérard', currency: 'EUR' } });
  bo.stub.on('GET', '/tenants/lucia-nunez', { json: { id: 'lucia-nunez', name: 'Lucia Núñez', currency: 'CHF' } });
});
const send = (method: 'post' | 'put', path: string, cookie: string) =>
  request(bo.app)[method](path).set('Cookie', cookie).set('X-PTA-Request', '1');

/** The business's online payments: its Stripe account's state, and the way to Stripe's onboarding. */
describe('payments', () => {
  it("tells the account's state", async () => {
    bo.stub.on('GET', '/payments/account', { json: {
      mode: 'NONE', account: 'acct_1', chargesEnabled: false, detailsSubmitted: true, payoutsEnabled: false, currency: 'eur' } });
    const res = await request(bo.app).get('/api/payments').set('Cookie', fabien);
    expect(res.status).toBe(200);
    expect(res.body).toMatchObject({ mode: 'NONE', detailsSubmitted: true, currency: 'eur' });
  });

  it("comes back from Stripe's onboarding to the payments page", async () => {
    bo.stub.on('POST', '/payments/account/onboarding', { json: { url: 'https://connect.stripe.test/setup/s/x' } });
    const res = await send('post', '/api/payments/onboarding', fabien).send({ country: 'PT' });
    expect(res.status).toBe(200);
    expect(res.body.url).toBe('https://connect.stripe.test/setup/s/x');
    expect(bo.stub.received('POST', '/payments/account/onboarding')[0].body).toEqual({
      email: 'fabien@example.ch', country: 'PT', returnUrl: 'https://office.test/payments?from=stripe',
      refreshUrl: 'https://office.test/payments?expired=1',
    });
  });

  it('tells why it cannot be set up', async () => {
    bo.stub.on('POST', '/payments/account/onboarding', { status: 409, type: 'application/problem+json', body: JSON.stringify({
      status: 409, detail: "Payments of fabien-gerard go to the platform's own Stripe account: there is nothing to connect." }) });
    const res = await send('post', '/api/payments/onboarding', fabien).send({});
    expect(res.status).toBe(409);
    expect(res.body.detail).toContain('nothing to connect');
  });

  it('lists what was paid, with who paid, for the owner only', async () => {
    const NORA = '20000000-0000-0000-0000-000000000001';
    const order = { article: LATIN, articleName: 'Card', amount: 9000, currency: 'chf', status: 'ACTIVATED', paidAt: '2026-12-04T09:30:00Z' };
    bo.stub.on('GET', '/payments', { json: [
      { ...order, id: '1', customer: NORA, status: 'REFUNDED', refundedAt: '2026-12-04T15:00:00Z' },
      { ...order, id: '2', customer: NORA, status: 'PAID', refunding: true },
      { ...order, id: '3', customer: '8a5e0f4c-0000-3000-8000-000000000001', buyer: 'lucia-nunez' },
      { ...order, id: '4', customer: '06d20ae1-98ed-33e6-a017-aabcd1d624aa', gift: LATIN },
      { ...order, id: '5', customer: '06d20ae1-98ed-43e6-a017-aabcd1d624aa', gift: LATIN },
    ] });
    bo.stub.on('GET', '/customers', { json: [{ id: { id: NORA }, firstName: { content: 'Nora' }, lastName: { content: 'Fischer' } }] });
    const received = () => request(bo.app).get('/api/payments/received');
    const list = (await received().set('Cookie', fabien)).body;
    expect(list[0]).toEqual({ id: '1', paidAt: '2026-12-04T09:30:00Z', customerId: NORA, payer: 'Nora Fischer', team: false, articleName: 'Card',
      amount: 9000, currency: 'chf', state: 'REFUNDED', refundedAt: '2026-12-04T15:00:00Z' });
    expect(list.map((p: { state: string }) => p.state)).toEqual(['REFUNDED', 'REFUNDING', 'PAID', 'PAID', 'PAID']);
    expect(list.slice(2)).toEqual([
      expect.objectContaining({ payer: 'Lucia Núñez', team: false }), expect.objectContaining({ team: true }), expect.objectContaining({ team: false })]);
    expect(list.map((p: { customerId?: string }) => p.customerId)).toEqual([NORA, NORA, undefined, undefined, undefined]);
    // without the clients, the payments still show
    bo.stub.on('GET', '/customers', { status: 503 });
    expect((await received().set('Cookie', fabien)).body).toHaveLength(5);
    expect((await received().set('Cookie', dana)).status).toBe(403);
    bo.stub.on('GET', '/payments', { status: 503 });
    const failed = await received().set('Cookie', fabien);
    expect(failed.status).toBe(502);
    expect(failed.body.detail).toBe('The payments are temporarily unavailable.');
  });

  it('lets only the owner set up where the money goes', async () => {
    bo.stub.on('GET', '/payments/account', { json: { mode: 'NONE' } });
    expect((await request(bo.app).get('/api/payments').set('Cookie', dana)).status).toBe(200);
    expect((await send('post', '/api/payments/onboarding', dana).send({})).status).toBe(403);
    expect(bo.stub.received('POST', '/payments/account/onboarding')).toHaveLength(0);
  });
});

/** Fabien's business in the marketplace: its owner sells and buys packs. */
describe('the marketplace', () => {
  it("lets the owner write a pack priced in the business's currency", async () => {
    bo.stub.on('POST', '/packs', { status: 201, json: { id: 'p1' } });
    expect((await send('post', '/api/marketplace/packs', fabien)
      .send({ title: { en: 'Strength' }, price: 29, currency: 'XXX', seller: 'someone' })).status).toBe(201);
    const sent = bo.stub.received('POST', '/packs')[0];
    expect(sent.headers['x-pta-tenant']).toBe('fabien-gerard');
    expect(sent.body.seller).toBeUndefined();
    expect(sent.body.currency).toBe('EUR');
  });

  it("lets the owner buy another business's pack, paid to the seller", async () => {
    bo.stub.on('GET', '/marketplace/packs', { json: [
      { id: LATIN, seller: 'lucia-nunez', title: { en: 'Latin cardio' }, price: 19, currency: 'CHF' }] });
    const offers = await request(bo.app).get('/api/marketplace/offers').set('Cookie', fabien);
    expect(offers.body.map((o: any) => o.sellerName)).toEqual(['Lucia Núñez']);
    bo.stub.on('GET', `/platform/packs/${LATIN}`, { json: { id: LATIN, seller: 'lucia-nunez' } });
    bo.stub.on('POST', '/checkouts/licences', { status: 201, json: {
      id: 'b1000000-0000-0000-0000-000000000001', status: 'PENDING', checkoutUrl: 'https://checkout.stripe.test/c/pay/cs_1' } });
    const buy = await send('post', `/api/marketplace/offers/${LATIN}/buy?language=fr`, fabien);
    expect(buy.status).toBe(200);
    expect(buy.body.url).toBe('https://checkout.stripe.test/c/pay/cs_1');
    const checkout = bo.stub.received('POST', '/checkouts/licences')[0];
    expect(checkout.headers['x-pta-tenant']).toBe('lucia-nunez');
    expect(checkout.body).toEqual({
      buyer: 'fabien-gerard', pack: LATIN, email: 'fabien@example.ch',
      successUrl: 'https://office.test/marketplace?order={order}&seller=lucia-nunez',
      cancelUrl: 'https://office.test/marketplace?cancelled=1', language: 'fr',
    });
    bo.stub.on('GET', '/orders/b1000000-0000-0000-0000-000000000001', { json: {
      id: 'b1000000-0000-0000-0000-000000000001', status: 'ACTIVATED', articleName: 'Latin cardio', customer: 'x', checkoutUrl: null } });
    const order = await request(bo.app).get('/api/marketplace/orders/b1000000-0000-0000-0000-000000000001?seller=lucia-nunez')
      .set('Cookie', fabien);
    expect(order.status).toBe(200);
    expect(order.body.status).toBe('ACTIVATED');
    expect(order.body.customer).toBeUndefined();
    const asked = bo.stub.received('GET', '/orders/b1000000-0000-0000-0000-000000000001')[0];
    expect(asked.query.get('buyer')).toBe('fabien-gerard');
    expect(asked.headers['x-pta-tenant']).toBe('lucia-nunez');
  });

  it('says when a seller has no online payments', async () => {
    bo.stub.on('GET', `/platform/packs/${LATIN}`, { json: { id: LATIN, seller: 'lucia-nunez' } });
    bo.stub.on('POST', '/checkouts/licences', { status: 503, type: 'application/problem+json',
      body: JSON.stringify({ status: 503, code: 'PaymentsNotConnected' }) });
    const res = await send('post', `/api/marketplace/offers/${LATIN}/buy`, fabien);
    expect(res.status).toBe(503);
    expect(res.body.detail).toBe('This seller cannot take payments online yet.');
  });

  const BOTTLE = '61000000-0000-0000-0000-000000000002';
  const VIDEO = '61000000-0000-0000-0000-000000000004';
  const article = (id: string, tag: string, more = {}) => ({ id: { id }, name: { content: `The ${tag}` }, description: { content: '-' },
    validity: { from: '2026-01-01', to: null }, price: { value: 24 }, profile: [{ name: tag }], grants: [], market: { clients: true, businessPrice: null }, ...more });
  const pack = { id: LATIN, title: { en: 'Latin cardio', fr: 'Cardio latino' }, description: { fr: 'Des pas' }, exercises: ['e1', 'e2'], price: 19, currency: 'EUR', status: 'PUBLISHED' };
  const offer = (kind: string, id: string, clients: object, businesses: object) =>
    send('put', `/api/marketplace/selling/${kind}/${id}`, fabien).send({ clients, businesses });

  it('shows what the business sells, to its customers and to other businesses', async () => {
    bo.stub.on('GET', '/packs', { json: [pack, { ...pack, id: BOTTLE.replace(/2$/, '9'), title: { en: 'Draft' }, exercises: [], price: null, status: 'DRAFT' }] });
    bo.stub.on('GET', '/articles', { json: [article(BOTTLE, 'PRODUCT', { market: { clients: false, businessPrice: 16 }, soldOut: true }),
      article(VIDEO, 'DIGITAL', { validity: { from: '2025-01-01', to: '2025-12-31' }, market: { clients: true, businessPrice: 40 } }),
      article('61000000-0000-0000-0000-000000000005', 'EXERCISES', { pack: LATIN, price: { value: 15 } })] });
    const items = (await request(bo.app).get('/api/marketplace/selling').set('Cookie', fabien)).body;
    expect(items.map((i: any) => [i.kind, i.id === LATIN, i.clients, i.businesses])).toEqual([
      ['EXERCISES', false, { on: false }, { on: false }],
      ['EXERCISES', true, { on: true, price: 15 }, { on: true, price: 19 }],
      ['DIGITAL', false, { on: false, price: 24 }, { on: false, price: 40 }], // closed
      ['PRODUCT', false, { on: false, price: 24 }, { on: true, price: 16 }]]);
  });

  it('offers a product to customers, businesses or both, the rest of it kept', async () => {
    bo.stub.on('GET', `/articles/${BOTTLE}`, { json: article(BOTTLE, 'PRODUCT', { soldOut: true, translations: { fr: { name: 'Gourde' } }, validity: { from: '2025-01-01', to: '2025-12-31' } }) });
    bo.stub.on('PUT', `/articles/${BOTTLE}`, { status: 204 });
    expect((await offer('PRODUCT', BOTTLE, { on: false, price: 24 }, { on: true, price: 16 })).status).toBe(204);
    const sent = bo.stub.received('PUT', `/articles/${BOTTLE}`)[0].body;
    expect(sent).toMatchObject({ name: { content: 'The PRODUCT' }, soldOut: true, translations: { fr: { name: 'Gourde' } }, price: { value: 24 },
      market: { clients: false, businessPrice: 16 } });
    expect(sent.validity).toEqual({ from: expect.not.stringContaining('2025') }); // it was closed
    expect(sent.id).toBeUndefined();
    expect((await offer('PRODUCT', BOTTLE, { on: true, price: null }, { on: false, price: null })).status).toBe(400);
    expect((await offer('DIGITAL', BOTTLE, { on: false, price: null }, { on: false, price: null })).status).toBe(404);
  });

  it('puts a pack in the shop with an article of its own', async () => {
    bo.stub.on('GET', `/packs/${LATIN}`, { json: pack });
    bo.stub.on('PUT', `/packs/${LATIN}`, { json: pack });
    bo.stub.on('GET', '/articles', { json: [] });
    bo.stub.on('POST', '/articles', { status: 201, json: {} });
    bo.stub.on('GET', '/tenants/fabien-gerard', { json: { currency: 'EUR', defaultLanguage: 'fr' } });
    expect((await offer('EXERCISES', LATIN, { on: true, price: 15 }, { on: false, price: null })).status).toBe(204);
    expect(bo.stub.received('PUT', `/packs/${LATIN}`)[0].body).toMatchObject({ status: 'WITHDRAWN', price: 19, currency: 'EUR', exercises: ['e1', 'e2'] });
    expect(bo.stub.received('POST', '/articles')[0].body).toMatchObject({ name: { content: 'Cardio latino' }, description: { content: 'Des pas' },
      price: { value: 15 }, profile: [{ name: 'EXERCISES' }], pack: LATIN, translations: { en: { name: 'Latin cardio' } } });

    // the article it has: changed, not doubled; and the pack then stays
    const selling = article(VIDEO, 'EXERCISES', { pack: LATIN });
    bo.stub.on('GET', '/articles', { json: [selling] });
    bo.stub.on('PUT', `/articles/${VIDEO}`, { status: 204 });
    expect((await offer('EXERCISES', LATIN, { on: true, price: 17 }, { on: true, price: 20 })).status).toBe(204);
    expect(bo.stub.received('PUT', `/articles/${VIDEO}`)[0].body).toMatchObject({ price: { value: 17 }, market: { clients: true } });
    expect(bo.stub.received('POST', '/articles')).toHaveLength(1);
    expect((await request(bo.app).delete(`/api/marketplace/packs/${LATIN}`).set('Cookie', fabien).set('X-PTA-Request', '1')).status).toBe(409);
  });

  it("buys another business's product, collected at its studio, or opened here", async () => {
    bo.stub.on('GET', '/articles/offers', { json: [
      { id: BOTTLE, seller: 'lucia-nunez', name: 'Gourde', description: '-', translations: { en: { name: 'Bottle' } }, digital: false, price: 16, soldOut: false, holds: [] },
      { id: VIDEO, seller: 'lucia-nunez', name: 'Vidéo', description: '-', digital: true, price: 40, soldOut: false, holds: ['Warm-up'] }] });
    const order = { id: 'b1000000-0000-0000-0000-000000000002', status: 'ACTIVATED', paidAt: '2026-12-27T09:00:00Z' };
    bo.stub.on('GET', '/purchases', { json: [
      { seller: 'lucia-nunez', order: { ...order, article: BOTTLE, articleName: 'Gourde', product: true } },
      { seller: 'lucia-nunez', order: { ...order, article: VIDEO, articleName: 'Vidéo', digital: true } }] });
    const offers = (await request(bo.app).get('/api/marketplace/products').set('Cookie', fabien)).body;
    expect(offers).toMatchObject([{ kind: 'PRODUCT', sellerName: 'Lucia Núñez', currency: 'CHF', names: { en: 'Bottle' }, held: false },
      { kind: 'DIGITAL', holds: ['Warm-up'], held: true }]);

    bo.stub.on('POST', '/checkouts/businesses', { status: 201, json: { checkoutUrl: 'https://checkout.stripe.test/c/pay/cs_2' } });
    expect((await send('post', `/api/marketplace/products/${BOTTLE}/buy?language=fr`, fabien)).body.url).toContain('cs_2');
    const checkout = bo.stub.received('POST', '/checkouts/businesses')[0];
    expect(checkout.headers['x-pta-tenant']).toBe('lucia-nunez');
    expect(checkout.body).toMatchObject({ buyer: 'fabien-gerard', article: BOTTLE, email: 'fabien@example.ch' });
    expect((await send('post', `/api/marketplace/products/${LATIN}/buy`, fabien)).status).toBe(404);

    const FILE = '61000000-0000-0000-0001-000000000001';
    bo.stub.on('GET', '/venues', { json: [{ name: 'Studio', address: 'Rue 1, Genève', accessNotes: 'code 1234' }] });
    bo.stub.on('GET', `/articles/${VIDEO}`, { json: article(VIDEO, 'DIGITAL', { contents: [{ id: FILE, title: 'Warm-up', fileName: 'w.mp3', contentType: 'audio/mpeg' }] }) });
    bo.stub.on('GET', `/articles/${VIDEO}/contents/${FILE}`, { type: 'audio/mpeg', body: Buffer.from('ID3 sound') });
    const bought = (await request(bo.app).get('/api/marketplace/purchases').set('Cookie', fabien)).body;
    expect(bought).toMatchObject([{ kind: 'PRODUCT', venues: [{ name: 'Studio', address: 'Rue 1, Genève' }] }, { kind: 'DIGITAL', contents: [{ id: FILE, title: 'Warm-up' }] }]);
    expect(JSON.stringify(bought)).not.toContain('1234');
    const file = (a: string) => request(bo.app).get(`/api/marketplace/purchases/${a}/files/${FILE}`).set('Cookie', fabien);
    const got = await file(VIDEO);
    expect([got.status, got.type]).toEqual([200, 'audio/mpeg']);
    expect(bo.stub.received('GET', `/articles/${VIDEO}/contents/${FILE}`)[0].headers['x-pta-tenant']).toBe('lucia-nunez');
    expect((await file(BOTTLE)).status).toBe(404); // not a digital product they bought
  });

  it("is the owner's", async () => {
    expect((await request(bo.app).get('/api/marketplace/packs').set('Cookie', dana)).status).toBe(403);
    expect((await request(bo.app).get('/api/marketplace/offers').set('Cookie', dana)).status).toBe(403);
  });
});
