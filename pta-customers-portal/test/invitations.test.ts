import { randomUUID } from 'node:crypto';
import request from 'supertest';
import { afterAll, beforeAll, beforeEach, describe, expect, it } from 'vitest';
import { ALICE, site, type Site } from './setup.ts';

const ID = randomUUID();

/** The invitations a participant sends, where the owner lets clients invite. */
describe('inviting a friend', () => {
  let s: Site;
  beforeAll(async () => { s = await site(); });
  afterAll(() => s.stub.close());
  beforeEach(() => {
    s.stub.reset();
    s.stub.on('POST', '/invitations', { status: 201, json: { id: ID, address: 'friend@example.test', expiresAt: '2027-01-26T10:00:00Z' } });
  });
  const send = (body: object, cookie: string | undefined = s.alice) => {
    const r = request(s.app).post('/api/me/invitations').set('X-PTA-Request', '1');
    return (cookie ? r.set('Cookie', cookie) : r).send(body);
  };

  it('is in their own name', async () => {
    const sent = await send({ address: ' friend@example.test ', language: 'fr', inviter: { kind: 'OWNER', id: 'x', name: 'François' } });
    expect(sent.status).toBe(201);
    expect(s.stub.received('POST', '/invitations')[0].body).toEqual({ address: 'friend@example.test', language: 'fr', inviter: { kind: 'CUSTOMER', id: ALICE } });
  });

  it('needs a participant, on the site', async () => {
    expect((await request(s.app).post('/api/me/invitations').set('X-PTA-Request', '1').send({ address: 'friend@example.test' })).status).toBe(401);
    expect((await send({ address: 'friend@example.test' }, s.as('erin'))).status).toBe(403);
    expect((await request(s.app).post('/api/me/invitations').set('Cookie', s.alice).send({ address: 'friend@example.test' })).status).toBe(403);
    expect((await request(s.app).get('/api/me/invitations')).status).toBe(401);
    expect(s.stub.received('POST', '/invitations')).toHaveLength(0);
  });

  it('tells how many are left and what became of theirs, not who registered', async () => {
    s.stub.on('GET', '/invitation-settings', { json: { sessions: [ID], clientsMayInvite: true, perClientPerYear: 5 } });
    s.stub.on('GET', `/invitations/left/${ALICE}`, { json: { left: 3 } });
    s.stub.on('GET', '/invitations', { json: [{ id: ID, inviter: { kind: 'CUSTOMER', id: ALICE, name: 'Alice' }, language: 'fr', sentAt: '2026-12-01T10:00:00Z',
      expiresAt: '2026-12-31T10:00:00Z', state: 'USED', customer: randomUUID(), customerName: 'Gina Guest', session: ID, passGiven: true }] });
    const mine = () => request(s.app).get('/api/me/invitations?inviter=someone-else').set('Cookie', s.alice);
    expect((await mine()).body).toEqual({ open: true, left: 3, rewarded: false, sent: [{ id: ID, state: 'USED', sentAt: '2026-12-01T10:00:00Z', expiresAt: '2026-12-31T10:00:00Z' }] });
    expect(s.stub.received('GET', '/invitations')[0].query.getAll('inviter')).toEqual([ALICE]);
    s.stub.on('GET', '/invitation-settings', { json: { sessions: [], clientsMayInvite: true, perClientPerYear: 5, obstacle: 'NO_SESSION' } });
    expect((await mine()).body.open).toBe(false);
  });

  it('says why it is refused, never whether the address is a client’s', async () => {
    const refused = async (status: number, code: string) => {
      s.stub.on('POST', '/invitations', { status, json: { code, detail: 'internal words' } });
      const { status: answered, body } = await send({ address: 'bob@example.ch' });
      return [answered, body.code, body.detail];
    };
    expect(await refused(409, 'AddressNotInvitable')).toEqual([409, 'AddressNotInvitable', "This address can't be invited."]);
    expect(await refused(429, 'InvitationLimitReached')).toEqual([429, 'InvitationLimitReached', 'No invitation left for now.']);
    expect(await refused(403, 'ClientsMayNotInvite')).toEqual([403, 'ClientsMayNotInvite', 'Invitations are closed for now.']);
    expect(await refused(400, 'x')).toEqual([400, 'InvalidAddress', 'This is not a valid e-mail address.']);
    expect((await refused(502, 'InvitationNotSent'))[0]).toBe(502);
  });

  it('is cancelled by who sent it', async () => {
    s.stub.on('DELETE', `/invitations/${ID}`, { status: 204 });
    expect((await request(s.app).delete(`/api/me/invitations/${ID}`).set('Cookie', s.alice).set('X-PTA-Request', '1')).status).toBe(204);
    expect(s.stub.received('DELETE', `/invitations/${ID}`)[0].query.get('inviter')).toBe(ALICE);
  });
});
