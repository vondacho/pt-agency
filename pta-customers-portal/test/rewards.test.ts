import { randomUUID } from 'node:crypto';
import request from 'supertest';
import { afterAll, beforeAll, beforeEach, describe, expect, it } from 'vitest';
import { ALICE, site, type Site } from './setup.ts';

const [ID, ZUMBA, YEARLY] = [randomUUID(), randomUUID(), randomUUID()];

/** What a participant gets for the new clients they bring. */
describe('rewards', () => {
  let s: Site;
  beforeAll(async () => { s = await site(); });
  afterAll(() => s.stub.close());
  beforeEach(() => {
    s.stub.reset();
    s.stub.on('GET', '/articles', { json: [{ id: { id: ZUMBA }, name: { content: 'Zumba' }, translations: { fr: { name: 'Zumba douce' } } }, { id: { id: YEARLY }, name: { content: 'Yearly' } }] });
  });
  const choose = (body: object, cookie: string | undefined = s.alice) => {
    const r = request(s.app).post(`/api/me/rewards/${ID}/choice`).set('X-PTA-Request', '1');
    return (cookie ? r.set('Cookie', cookie) : r).send(body);
  };

  it('are theirs only, and never tell who the new client is', async () => {
    const base = { client: ALICE, clientName: 'Alice', friend: randomUUID(), friendName: 'Gina Guest', earnedAt: '2026-12-01T10:00:00Z' };
    s.stub.on('GET', '/rewards', { json: [
      { id: ID, ...base, source: 'INVITATION', kind: 'SESSION', amount: 1, state: 'TO_CHOOSE', chooseBefore: '2027-12-01T10:00:00Z', sessions: [ZUMBA, randomUUID()] },
      { id: 'r2', ...base, source: 'GIFT', kind: 'MONTHS', amount: 1, state: 'GIVEN', article: YEARLY, articleName: 'Yearly', from: '2026-12-01', to: '2026-12-31', sessions: [] }] });
    const { body } = await request(s.app).get('/api/me/rewards?client=someone-else').set('Cookie', s.alice);
    expect(s.stub.received('GET', '/rewards')[0].query.getAll('client')).toEqual([ALICE]);
    expect(body[0]).toMatchObject({ id: ID, kind: 'SESSION', state: 'TO_CHOOSE', sessions: [{ id: ZUMBA, name: 'Zumba', names: { fr: 'Zumba douce' } }] });
    expect(body[1]).toMatchObject({ kind: 'MONTHS', name: 'Yearly', from: '2026-12-01', to: '2026-12-31' });
    expect(JSON.stringify(body)).not.toMatch(/Gina|friend/);
  });

  it('stay readable without the catalogue, unless one is to choose', async () => {
    s.stub.on('GET', '/articles', { status: 503, json: {} });
    const given = { id: ID, kind: 'MONTHS', amount: 1, state: 'GIVEN', article: YEARLY, articleName: 'Yearly', sessions: [] };
    s.stub.on('GET', '/rewards', { json: [given] });
    const mine = () => request(s.app).get('/api/me/rewards').set('Cookie', s.alice);
    expect((await mine()).body[0].name).toBe('Yearly');
    s.stub.on('GET', '/rewards', { json: [{ ...given, kind: 'SESSION', state: 'TO_CHOOSE', sessions: [ZUMBA] }] });
    expect((await mine()).status).toBeGreaterThanOrEqual(500);
  });

  it('are chosen in their own name, on the site', async () => {
    s.stub.on('POST', `/rewards/${ID}/choice`, { status: 204 });
    expect((await choose({ session: ZUMBA, client: 'someone-else' })).status).toBe(204);
    expect(s.stub.received('POST', `/rewards/${ID}/choice`)[0].body).toEqual({ client: ALICE, session: ZUMBA });
    expect((await request(s.app).post(`/api/me/rewards/${ID}/choice`).set('X-PTA-Request', '1').send({ session: ZUMBA })).status).toBe(401);
    expect((await request(s.app).post(`/api/me/rewards/${ID}/choice`).set('Cookie', s.alice).send({ session: ZUMBA })).status).toBe(403);
    expect((await choose({})).status).toBe(400);
    expect((await request(s.app).get('/api/me/rewards')).status).toBe(401);
    expect(s.stub.received('POST', `/rewards/${ID}/choice`)).toHaveLength(1);
  });

  it('say why a session is refused', async () => {
    s.stub.on('POST', `/rewards/${ID}/choice`, { status: 409, json: { code: 'FreePassAlreadyHeld', detail: 'internal words' } });
    const refused = await choose({ session: ZUMBA });
    expect([refused.status, refused.body.code]).toEqual([409, 'FreePassAlreadyHeld']);
    expect(JSON.stringify(refused.body)).not.toContain('internal');
  });

  it('are announced as the owner decided; nothing while that cannot be read', async () => {
    s.stub.on('GET', '/reward-settings', { json: { forInvitations: true, forGifts: { [YEARLY]: 1 } } });
    s.stub.on('GET', '/invitation-settings', { json: { sessions: [ZUMBA], clientsMayInvite: true } });
    s.stub.on('GET', `/invitations/left/${ALICE}`, { json: { left: 3 } });
    s.stub.on('GET', '/invitations', { json: [] });
    const get = (path: string) => request(s.app).get(path).set('Cookie', s.alice);
    expect((await get('/api/me/reward-offers')).body).toEqual({ [YEARLY]: 1 });
    expect((await get('/api/me/invitations')).body.rewarded).toBe(true);
    s.stub.on('GET', '/reward-settings', { status: 503, json: {} });
    expect((await get('/api/me/reward-offers')).body).toEqual({});
    expect((await get('/api/me/invitations')).body).toMatchObject({ open: true, rewarded: false });
  });
});
