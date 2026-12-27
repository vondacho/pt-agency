import request from 'supertest';
import { afterAll, beforeAll, beforeEach, describe, expect, it } from 'vitest';
import { backOffice } from './setup.ts';

const CARD = '50000000-0000-0000-0000-000000000004';
const GUEST = '20000000-0000-0000-0000-00000000000c';
const ID = '90000000-0000-0000-0000-000000000002';
const GIFT = {
  id: ID, address: 'guest@example.test', giver: { kind: 'OWNER', id: 'francois', name: 'François' }, language: 'fr', item: { article: CARD, name: 'Carte 10', duration: 'P3M', sessions: 10 },
  createdAt: '2026-12-01T10:00:00Z', expiresAt: '2027-12-01T10:00:00Z', state: 'SENT', mailed: true, resends: 3,
};
let bo: Awaited<ReturnType<typeof backOffice>>;
let dana: string;
let owner: string;
beforeAll(async () => {
  bo = await backOffice();
  dana = bo.as('dana', { 'francois-marques': ['staff'] });
  owner = bo.as('francois', { 'francois-marques': ['staff', 'owner'] }, { given_name: 'François', name: 'François Marques' });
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
    expect(done.body).toMatchObject({ id: ID, address: 'guest@example.test', article: 'Carte 10', state: 'SENT', resends: 3 });
    const [sent] = bo.stub.received('POST', '/gifts');
    expect(sent.body).toEqual({ ...NEW, address: 'guest@example.test', giver: { kind: 'OWNER', id: 'francois', name: 'François' } });
    expect(sent.headers['x-pta-tenant']).toBe('francois-marques');
  });

  it('are nobody else’s to offer for free, see or cancel', async () => {
    for (const cookie of [dana, bo.as('luisa', { 'luisa-castaneda': ['staff', 'owner'] })]) {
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
    expect(body[0]).toMatchObject({ address: 'guest@example.test', giver: 'François', giverKind: 'OWNER', state: 'SENT' });
    expect(body[1]).toMatchObject({ state: 'USED', customer: { id: GUEST, name: 'Gina Guest' } });
  });

  it('are sent again, and cancelled', async () => {
    bo.stub.on('POST', `/gifts/${ID}/resend`, { json: { ...GIFT, resends: 2 } });
    bo.stub.on('DELETE', `/gifts/${ID}`, { status: 204 });
    expect((await call('post', `/api/gifts/${ID}/resend`, owner, { address: 'right@example.test' })).body.resends).toBe(2);
    expect(bo.stub.received('POST', `/gifts/${ID}/resend`)[0].body).toEqual({ address: 'right@example.test' });
    expect((await call('delete', `/api/gifts/${ID}`, owner)).status).toBe(204);
  });
});
