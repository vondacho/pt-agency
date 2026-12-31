import request from 'supertest';
import { afterAll, beforeAll, beforeEach, describe, expect, it } from 'vitest';
import { backOffice } from './setup.ts';

const ZUMBA = '50000000-0000-0000-0000-000000000003';
const GUEST = '20000000-0000-0000-0000-00000000000c';
const ID = '90000000-0000-0000-0000-000000000001';
const SETTINGS = { sessions: [ZUMBA], clientsMayInvite: false, perClientPerYear: 5, perCoachPerYear: 4, perStaffPerYear: 3 };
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
  bo.stub.on('POST', '/invitations', { status: 201, json: { id: ID, address: 'guest@example.test', expiresAt: '2027-01-26T10:00:00Z' } });
  bo.stub.on('GET', '/articles', { json: [{ id: { id: ZUMBA }, name: { content: 'Zumba' } }] });
});
const post = (cookie: string, body: object) => request(bo.app).post('/api/invitations').set('Cookie', cookie).set('X-PTA-Request', '1').send(body);

describe('invitations', () => {
  it('are sent by the staff and the owner, in their own name', async () => {
    const forged = { address: ' guest@example.test ', language: 'fr', inviter: { kind: 'CUSTOMER', id: 'x', name: 'Someone else' } };
    expect((await post(dana, forged)).status).toBe(201);
    expect((await post(owner, forged)).status).toBe(201);
    expect(bo.stub.received('POST', '/invitations').map((r) => r.body)).toEqual([
      { address: 'guest@example.test', language: 'fr', inviter: { kind: 'STAFF', id: 'dana', name: 'dana' } },
      { address: 'guest@example.test', language: 'fr', inviter: { kind: 'OWNER', id: 'fabien', name: 'Fabien' } },
    ]);
    expect(bo.stub.received('POST', '/invitations')[0].headers['x-pta-tenant']).toBe('fabien-gerard');
  });

  it('are nobody else’s', async () => {
    for (const cookie of [bo.as('lea', { 'fabien-gerard': ['coach'] }), bo.as('lucia', { 'lucia-nunez': ['staff', 'owner'] })]) {
      expect((await post(cookie, { address: 'guest@example.test' })).status).toBe(403);
      expect((await request(bo.app).get('/api/invitations').set('Cookie', cookie)).status).toBe(403);
    }
    expect((await request(bo.app).post('/api/invitations').set('Cookie', dana).send({ address: 'guest@example.test' })).status).toBe(403);
    expect(bo.stub.received('POST', '/invitations')).toHaveLength(0);
  });

  it('say why they are refused', async () => {
    bo.stub.on('POST', '/invitations', { status: 409, json: { code: 'AlreadyClient', detail: 'This address belongs to a client already.' } });
    const known = await post(dana, { address: 'alice@example.ch' });
    expect([known.status, known.body.detail]).toEqual([409, 'This address belongs to a client already.']);
    bo.stub.on('POST', '/invitations', { status: 400, json: { detail: 'should match ^(...)$' } });
    expect((await post(dana, { address: 'nobody' })).body.detail).toBe('This is not a valid e-mail address.');
    expect((await post(dana, {})).status).toBe(400);
  });

  it('are listed with who registered and what they chose', async () => {
    const base = { inviter: { kind: 'COACH', id: 'z', name: 'Marco' }, language: 'fr', sentAt: '2026-12-01T10:00:00Z', expiresAt: '2026-12-31T10:00:00Z' };
    bo.stub.on('GET', '/invitations', { json: [
      { id: ID, ...base, state: 'USED', customer: GUEST, customerName: 'Gina Guest', session: ZUMBA, passGiven: true },
      { id: ID, ...base, address: 'other@example.test', state: 'SENT', passGiven: false }] });
    bo.stub.on('GET', '/customers', { json: [] });
    const res = await request(bo.app).get('/api/invitations').set('Cookie', dana);
    expect(res.body[0]).toMatchObject({ inviter: 'Marco', inviterKind: 'COACH', state: 'USED', customer: { id: GUEST, name: 'Gina Guest' }, session: 'Zumba' });
    expect(res.body[0].address).toBeUndefined();
    expect(res.body[1]).toMatchObject({ address: 'other@example.test', state: 'SENT' });
  });

  it('no longer tell the staff who closed their account', async () => {
    bo.stub.on('GET', '/invitations', { json: [{ id: ID, inviter: { kind: 'COACH', id: 'z', name: 'Marco' }, address: 'gina@example.test', state: 'USED',
      customer: GUEST, customerName: 'Gina Guest' }] });
    bo.stub.on('GET', '/customers', { json: [{ id: { id: GUEST }, closing: { by: 'CLIENT' } }] });
    const [invitation] = (await request(bo.app).get('/api/invitations').set('Cookie', dana)).body;
    expect(invitation.customer).toEqual({ id: GUEST, former: true });
    expect(invitation.address).toBeUndefined();
  });

  it('are counted for who is signed in', async () => {
    bo.stub.on('GET', '/invitations/left', { json: { left: 2 } }, { kind: 'STAFF', inviter: 'dana' });
    bo.stub.on('GET', '/invitations/left', { json: {} }, { kind: 'OWNER', inviter: 'fabien' });
    expect((await request(bo.app).get('/api/invitations/left?inviter=x').set('Cookie', dana)).body).toEqual({ left: 2 });
    expect((await request(bo.app).get('/api/invitations/left').set('Cookie', owner)).body).toEqual({});
  });

  it('are cancelled', async () => {
    bo.stub.on('DELETE', `/invitations/${ID}`, { status: 204 });
    expect((await request(bo.app).delete(`/api/invitations/${ID}`).set('Cookie', dana).set('X-PTA-Request', '1')).status).toBe(204);
  });

  it('offer what the owner decides', async () => {
    bo.stub.on('GET', '/invitation-settings', { json: { ...SETTINGS, sessions: [], obstacle: 'NO_SESSION' } });
    bo.stub.on('PUT', '/invitation-settings', { json: SETTINGS });
    expect((await request(bo.app).get('/api/invitation-settings').set('Cookie', dana)).body.obstacle).toBe('NO_SESSION');
    const save = (cookie: string, body: object) => request(bo.app).put('/api/invitation-settings').set('Cookie', cookie).set('X-PTA-Request', '1').send(body);
    expect((await save(dana, SETTINGS)).status).toBe(403);
    expect((await save(owner, { ...SETTINGS, sessions: ['zumba'] })).status).toBe(400);
    expect(bo.stub.received('PUT', '/invitation-settings')).toHaveLength(0);
    expect((await save(owner, SETTINGS)).body).toEqual(SETTINGS);
    expect(bo.stub.received('PUT', '/invitation-settings')[0].body).toEqual(SETTINGS);
  });
});
