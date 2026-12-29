import request from 'supertest';
import { afterAll, beforeAll, beforeEach, describe, expect, it } from 'vitest';
import { backOffice } from './setup.ts';

const CARD = '50000000-0000-0000-0000-000000000004';
const GUEST = '20000000-0000-0000-0000-00000000000c';
const ID = '90000000-0000-0000-0000-000000000002';
const GIFT = {
  id: ID, address: 'guest@example.test', giver: { kind: 'OWNER', id: 'fabien', name: 'Fabien' }, language: 'fr', item: { article: CARD, name: 'Carte 10', duration: 'P3M', sessions: 10 },
  createdAt: '2026-12-01T10:00:00Z', expiresAt: '2027-12-01T10:00:00Z', state: 'SENT', mailed: true, resends: 3,
};
let bo: Awaited<ReturnType<typeof backOffice>>;
let dana: string;
let owner: string;
beforeAll(async () => {
  bo = await backOffice();
  dana = bo.as('dana', { 'fabien-gerard': ['staff'] });
  owner = bo.as('fabien', { 'fabien-gerard': ['staff', 'owner'] }, { given_name: 'Fabien', name: 'Fabien Gérard' });
});
afterAll(() => bo.stub.close());
beforeEach(() => {
  bo.stub.reset();
  bo.stub.on('POST', '/gifts', { status: 201, json: GIFT });
});
const call = (method: 'get' | 'post' | 'delete', path: string, cookie: string, body?: object) =>
  request(bo.app)[method](path).set('Cookie', cookie).set('X-PTA-Request', '1').send(body);
const NEW = { address: ' guest@example.test ', language: 'fr', message: 'Bravo !', article: CARD };

describe('gifts', () => {
  it('are offered by the owner, in their own name', async () => {
    const done = await call('post', '/api/gifts', owner, { ...NEW, giver: { kind: 'CUSTOMER', id: 'x', name: 'Someone else' } });
    expect(done.status).toBe(201);
    expect(done.body).toMatchObject({ id: ID, address: 'guest@example.test' });
    const [sent] = bo.stub.received('POST', '/gifts');
    expect(sent.body).toEqual({ ...NEW, address: 'guest@example.test', giver: { kind: 'OWNER', id: 'fabien', name: 'Fabien' } });
    expect(sent.headers['x-pta-tenant']).toBe('fabien-gerard');
  });

  it('are for the business’s staff only', async () => {
    for (const cookie of [bo.as('lea', { 'fabien-gerard': ['coach'] }), bo.as('lucia', { 'lucia-nunez': ['staff', 'owner'] })]) {
      expect((await call('post', '/api/gifts', cookie, NEW)).status).toBe(403);
      expect((await call('get', '/api/gifts', cookie)).status).toBe(403);
      expect((await call('get', '/api/gifts/availability', cookie)).status).toBe(403);
      expect((await call('post', `/api/gifts/${ID}/resend`, cookie, {})).status).toBe(403);
      expect((await call('delete', `/api/gifts/${ID}`, cookie)).status).toBe(403);
    }
    expect((await request(bo.app).post('/api/gifts').set('Cookie', owner).send(NEW)).status).toBe(403);
    expect(bo.stub.received('POST', '/gifts')).toHaveLength(0);
  });

  it('say why they are refused', async () => {
    const refused = async (status: number, json: object) => {
      bo.stub.on('POST', '/gifts', { status, json });
      const { status: answered, body } = await call('post', '/api/gifts', owner, NEW);
      return [answered, body.detail];
    };
    expect(await refused(400, { code: 'GiftMessageInvalid', detail: 'The message is not valid: no links.' })).toEqual([400, 'The message is not valid: no links.']);
    expect(await refused(400, { code: 'EmailAddressInvalid', detail: 'should match ^(...)$' })).toEqual([400, 'This is not a valid e-mail address.']);
    expect(await refused(429, { code: 'GiftLimitReached', detail: 'No more gifts for now.' })).toEqual([429, 'No more gifts for now.']);
    expect((await call('post', '/api/gifts', owner, { ...NEW, address: '' })).status).toBe(400);
    expect((await call('post', '/api/gifts', owner, { ...NEW, article: undefined })).status).toBe(400);
  });

  it('are listed with whose they are', async () => {
    bo.stub.on('GET', '/gifts', { json: [GIFT, { ...GIFT, address: null, state: 'USED', customer: GUEST, customerName: 'Gina Guest' }] });
    const { body } = await call('get', '/api/gifts', owner);
    expect(body[0]).toMatchObject({ address: 'guest@example.test', giver: 'Fabien', giverKind: 'OWNER', state: 'SENT' });
    expect(body[1]).toMatchObject({ state: 'USED', customer: { id: GUEST, name: 'Gina Guest' } });
  });

  it('are sent again, and cancelled', async () => {
    bo.stub.on('POST', `/gifts/${ID}/resend`, { json: { ...GIFT, resends: 2 } });
    bo.stub.on('DELETE', `/gifts/${ID}`, { status: 204 });
    expect((await call('post', `/api/gifts/${ID}/resend`, owner, { address: 'right@example.test' })).body.resends).toBe(2);
    expect(bo.stub.received('POST', `/gifts/${ID}/resend`)[0].body).toEqual({ address: 'right@example.test' });
    bo.stub.on('GET', `/gifts/${ID}`, { json: GIFT });
    expect((await call('delete', `/api/gifts/${ID}`, owner)).status).toBe(204);
  });

  describe('of the staff', () => {
    const ORDER = '70000000-0000-0000-0000-000000000001';
    const PAGE = 'https://checkout.stripe.test/1';
    const DANAS = { ...GIFT, giver: { kind: 'STAFF', id: 'dana', name: 'dana' } };
    const order = (status: string) => ({ id: ORDER, gift: ID, amount: 12000, currency: 'chf', status });

    it('are paid at the shop’s price, in their own name', async () => {
      bo.stub.on('POST', '/gifts', { status: 201, json: { ...DANAS, state: 'UNPAID' } });
      bo.stub.on('POST', '/checkouts/gifts', { status: 201, json: { id: ORDER, checkoutUrl: PAGE } });
      const done = await call('post', '/api/gifts', dana, { ...NEW, giver: { kind: 'OWNER', id: 'fabien', name: 'Fabien' } });
      expect([done.status, done.body]).toEqual([201, { id: ID, checkoutUrl: PAGE }]);
      expect((bo.stub.received('POST', '/gifts')[0].body as { giver: object }).giver).toEqual({ kind: 'STAFF', id: 'dana', name: 'dana' });
      const [paid] = bo.stub.received('POST', '/checkouts/gifts');
      expect(paid.body).toEqual({ gift: ID, giver: 'dana', language: 'fr', successUrl: 'https://office.test/gifts?order={order}', cancelUrl: 'https://office.test/gifts?cancelled=1' });
      expect(paid.headers['x-pta-tenant']).toBe('fabien-gerard');

      // the payment page not opening: the gift is kept, to be paid later
      bo.stub.on('POST', '/checkouts/gifts', { status: 502, json: {} });
      expect((await call('post', '/api/gifts', dana, NEW)).body).toEqual({ id: ID });
      bo.stub.on('POST', '/checkouts/gifts', { status: 503, json: { code: 'PaymentsNotConnected', detail: 'x' } });
      const refused = await call('post', `/api/gifts/${ID}/payment`, dana, {});
      expect([refused.status, refused.body.code]).toEqual([503, 'NoPayment']);
    });

    it('are the only ones they see, without who used them', async () => {
      bo.stub.on('GET', '/gifts', { json: [{ ...DANAS, state: 'USED', payment: ORDER, customer: GUEST, customerName: 'Gina Guest' }] }, { giver: 'dana' });
      bo.stub.on('GET', '/orders/gifts', { json: [order('ACTIVATED')] });
      const { body } = await call('get', '/api/gifts', dana);
      expect(body).toHaveLength(1);
      expect(body[0]).toMatchObject({ state: 'USED', amount: 12000, currency: 'chf' });
      expect(JSON.stringify(body)).not.toMatch(/Gina|refundable/);
    });

    it('are theirs to send again and cancel, not to refund', async () => {
      bo.stub.on('POST', `/gifts/${ID}/resend`, { json: DANAS });
      bo.stub.on('DELETE', `/gifts/${ID}`, { status: 409, json: { code: 'GiftPaid', detail: 'This gift is paid.' } });
      await call('post', `/api/gifts/${ID}/resend`, dana, {});
      expect(bo.stub.received('POST', `/gifts/${ID}/resend`)[0].query.get('giver')).toBe('dana');
      const refused = await call('delete', `/api/gifts/${ID}`, dana);
      expect([refused.status, refused.body.detail]).toEqual([409, 'This gift is paid.']);
      expect(bo.stub.received('DELETE', `/gifts/${ID}`)[0].query.get('giver')).toBe('dana');
      expect((await call('post', `/api/gifts/${ID}/refund`, dana)).status).toBe(403);
    });

    it('need online payments, the owner’s do not', async () => {
      bo.stub.on('GET', '/gifts/availability', { json: {} });
      bo.stub.on('GET', '/checkouts/availability', { json: { available: false } });
      expect((await call('get', '/api/gifts/availability', dana)).body).toEqual({ obstacle: 'NO_PAYMENT' });
      expect((await call('get', '/api/gifts/availability', owner)).body).toEqual({});
      bo.stub.on('GET', '/checkouts/availability', { status: 503 });
      expect((await call('get', '/api/gifts/availability', dana)).body).toEqual({ obstacle: 'PAYMENT_UNAVAILABLE' });
      bo.stub.on('GET', '/checkouts/availability', { json: { available: true } });
      expect((await call('get', '/api/gifts/availability', dana)).body).toEqual({});
    });

    it('are followed once paid', async () => {
      bo.stub.on('GET', `/orders/${ORDER}`, { json: order('PAID') }, { account: 'dana' });
      expect((await call('get', `/api/gifts/payments/${ORDER}`, dana)).body).toEqual({ status: 'PAID' });
      expect((await call('get', `/api/gifts/payments/${ORDER}`, owner)).status).toBe(404);
    });

    it('are refunded by the owner, not just cancelled', async () => {
      bo.stub.on('GET', `/gifts/${ID}`, { json: { ...DANAS, payment: ORDER } });
      expect((await call('delete', `/api/gifts/${ID}`, owner)).status).toBe(409);
      expect(bo.stub.received('DELETE', `/gifts/${ID}`)).toHaveLength(0);

      bo.stub.on('GET', '/orders/gifts', { json: [order('ACTIVATED')] });
      bo.stub.on('POST', `/orders/${ORDER}/gift-refund`, { json: order('REFUNDED') });
      expect((await call('post', `/api/gifts/${ID}/refund`, owner)).body).toEqual({ amount: 12000, currency: 'chf' });
      bo.stub.on('POST', `/orders/${ORDER}/gift-refund`, { status: 409, json: { code: 'GiftNotRefundable', detail: 'It was used.' } });
      expect((await call('post', `/api/gifts/${ID}/refund`, owner)).body.detail).toBe('It was used.');
      bo.stub.on('GET', '/orders/gifts', { json: [] });
      expect((await call('post', `/api/gifts/${ID}/refund`, owner)).status).toBe(404);
    });

    it('tell the owner what became of the payment', async () => {
      const states = async (gift: object, orders: object[] | null) => {
        bo.stub.on('GET', '/gifts', { json: [{ ...DANAS, ...gift }] });
        bo.stub.on('GET', '/orders/gifts', orders ? { json: orders } : { status: 500 });
        const [{ state, refundable }] = (await call('get', '/api/gifts', owner)).body;
        return [state, refundable];
      };
      expect(await states({ state: 'UNPAID' }, [])).toEqual(['UNPAID', false]);
      expect(await states({ state: 'UNPAID' }, [order('PAID')])).toEqual(['SENDING', true]);
      expect(await states({ mailed: false, payment: ORDER }, [order('PAID')])).toEqual(['SENDING', true]);
      expect(await states({ payment: ORDER }, [order('ACTIVATED')])).toEqual(['SENT', true]);
      expect(await states({ payment: ORDER }, null)).toEqual(['SENT', false]);
      expect(await states({ state: 'EXPIRED', payment: ORDER }, [order('ACTIVATED')])).toEqual(['EXPIRED', false]);
      // cancelled, the refund having failed: to be asked again
      expect(await states({ state: 'CANCELLED', payment: ORDER }, [order('ACTIVATED')])).toEqual(['CANCELLED', true]);
      expect(await states({ state: 'CANCELLED', payment: ORDER }, [order('REFUNDED')])).toEqual(['REFUNDED', false]);
    });
  });
});
