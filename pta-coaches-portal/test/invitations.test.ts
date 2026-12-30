import request from 'supertest';
import { afterAll, beforeAll, beforeEach, describe, expect, it } from 'vitest';
import { LEA, workspace, type Workspace } from './setup.ts';

const ID = '90000000-0000-0000-0000-000000000001';
let ws: Workspace;
let lea: string;
beforeAll(async () => {
  ws = await workspace();
  lea = ws.as(LEA, { 'lucia-nunez': ['coach'] }, { given_name: 'Léa', name: 'Léa Dubois' });
});
afterAll(() => ws.stub.close());
beforeEach(() => {
  ws.stub.reset();
  ws.stub.on('POST', '/invitations', { status: 201, json: { id: ID, address: 'guest@example.test', expiresAt: '2027-01-26T10:00:00Z' } });
});
const post = (body: object, cookie = lea) => request(ws.app).post('/api/invitations').set('Cookie', cookie).set('X-PTA-Request', '1').send(body);

describe('invitations', () => {
  it("are sent in the coach's own name, for the business of the host", async () => {
    const sent = await post({ address: ' guest@example.test ', language: 'fr', inviter: { kind: 'OWNER', id: 'x', name: 'Lucia' } });
    expect(sent.status).toBe(201);
    const [received] = ws.stub.received('POST', '/invitations');
    expect(received.body).toEqual({ address: 'guest@example.test', language: 'fr', inviter: { kind: 'COACH', id: LEA, name: 'Léa' } });
    expect(received.headers['x-pta-tenant']).toBe('lucia-nunez');
  });

  it('are those the coach sent', async () => {
    ws.stub.on('GET', '/invitation-settings', { json: { sessions: [], clientsMayInvite: false, perClientPerYear: 5, obstacle: 'NO_SESSION' } });
    ws.stub.on('GET', '/invitations', { json: [{ id: ID, inviter: { kind: 'COACH', id: LEA, name: 'Léa' }, language: 'fr', sentAt: '2026-12-01T10:00:00Z',
      expiresAt: '2026-12-31T10:00:00Z', state: 'USED', customer: 'c', customerName: 'Gina Guest', passGiven: true }] });
    ws.stub.on('GET', '/invitations/left', { json: { left: 4 } }, { kind: 'COACH', inviter: LEA });
    const res = await request(ws.app).get('/api/invitations?inviter=someone-else').set('Cookie', lea);
    expect(res.body).toMatchObject({ obstacle: 'NO_SESSION', left: 4, sent: [{ id: ID, state: 'USED', customer: 'Gina Guest' }] });
    expect(ws.stub.received('GET', '/invitations')[0].query.getAll('inviter')).toEqual([LEA]);
  });

  it('no longer tell who registered, then closed their account', async () => {
    ws.stub.on('GET', '/invitation-settings', { json: {} });
    ws.stub.on('GET', '/invitations', { json: [{ id: ID, address: 'gina@example.test', state: 'USED', customer: 'c', customerName: 'Gina Guest' }] });
    ws.stub.on('GET', '/customers/c', { json: { closing: { by: 'CLIENT' } } });
    const { sent } = (await request(ws.app).get('/api/invitations').set('Cookie', lea)).body;
    expect(sent).toEqual([{ id: ID, state: 'USED', former: true }]);
  });

  it('are cancelled by who sent them', async () => {
    ws.stub.on('DELETE', `/invitations/${ID}`, { status: 204 });
    const cancel = (id: string) => request(ws.app).delete(`/api/invitations/${id}`).set('Cookie', lea).set('X-PTA-Request', '1');
    expect((await cancel(ID)).status).toBe(204);
    expect(ws.stub.received('DELETE', `/invitations/${ID}`)[0].query.get('inviter')).toBe(LEA);
    ws.stub.on('DELETE', `/invitations/${ID}`, { status: 404, json: { code: 'InvitationUnknown', detail: 'No such invitation.' } });
    expect((await cancel(ID)).status).toBe(404);
  });

  it('say why they are refused', async () => {
    ws.stub.on('POST', '/invitations', { status: 409, json: { code: 'AlreadyClient', detail: 'This address belongs to a client already.' } });
    const known = await post({ address: 'alice@example.ch' });
    expect([known.status, known.body.detail, known.body.code]).toEqual([409, 'This address belongs to a client already.', 'AlreadyClient']);
    ws.stub.on('POST', '/invitations', { status: 400, json: { detail: 'should match ^(...)$' } });
    expect((await post({ address: 'nobody' })).body.detail).toBe('This is not a valid e-mail address.');
    expect((await post({})).status).toBe(400);
  });

  it("are the business's coaches' only", async () => {
    for (const cookie of [ws.as('dana', { 'lucia-nunez': ['staff'] }), ws.as(LEA, { 'fabien-gerard': ['coach'] })]) {
      expect((await post({ address: 'guest@example.test' }, cookie)).status).toBe(403);
    }
    expect((await request(ws.app).post('/api/invitations').set('Cookie', lea).send({ address: 'guest@example.test' })).status).toBe(403);
    expect(ws.stub.received('POST', '/invitations')).toHaveLength(0);
  });
});
