import request from 'supertest';
import { afterAll, beforeAll, beforeEach, describe, expect, it } from 'vitest';
import { backOffice } from './setup.ts';

const ZUMBA = '50000000-0000-0000-0000-000000000003';
const YEARLY = '50000000-0000-0000-0000-000000000001';
const CLIENT = '20000000-0000-0000-0000-00000000000a';
const FRIEND = '20000000-0000-0000-0000-00000000000c';
let bo: Awaited<ReturnType<typeof backOffice>>;
let dana: string;
let owner: string;
beforeAll(async () => {
  bo = await backOffice();
  dana = bo.as('dana', { 'fabien-gerard': ['staff'] });
  owner = bo.as('fabien', { 'fabien-gerard': ['staff', 'owner'] });
});
afterAll(() => bo.stub.close());
beforeEach(() => bo.stub.reset());
const get = (cookie: string, path: string) => request(bo.app).get(path).set('Cookie', cookie);
const save = (cookie: string, body: object) => request(bo.app).put('/api/reward-settings').set('Cookie', cookie).set('X-PTA-Request', '1').send(body);

describe('rewards', () => {
  it('are shown to the staff, with who brought whom', async () => {
    const base = { client: CLIENT, clientName: 'Alice Martin', friend: FRIEND, earnedAt: '2026-12-01T10:00:00Z' };
    bo.stub.on('GET', '/rewards', { json: [
      { id: 'r1', ...base, source: 'INVITATION', kind: 'SESSION', amount: 1, state: 'GIVEN', article: ZUMBA, friendName: 'Gina Guest', sessions: [] },
      { id: 'r2', ...base, source: 'GIFT', kind: 'MONTHS', amount: 1, state: 'GIVEN', article: YEARLY, articleName: 'Yearly' }] });
    bo.stub.on('GET', '/articles', { json: [{ id: { id: ZUMBA }, name: { content: 'Zumba' } }] });
    bo.stub.on('GET', '/customers', { json: [{ id: { id: CLIENT } }, { id: { id: FRIEND } }] });
    const { body } = await get(dana, '/api/rewards');
    expect(body[0]).toMatchObject({ kind: 'SESSION', article: 'Zumba', client: { id: CLIENT, name: 'Alice Martin' }, friend: { id: FRIEND, name: 'Gina Guest' } });
    expect(body[1]).toMatchObject({ kind: 'MONTHS', article: 'Yearly' });
    expect(body[1].friend).toBeUndefined();
    expect(bo.stub.received('GET', '/rewards')[0].headers['x-pta-tenant']).toBe('fabien-gerard');
  });

  it('no longer tell the staff who closed their account', async () => {
    bo.stub.on('GET', '/rewards', { json: [{ id: 'r1', client: CLIENT, clientName: 'Alice Martin', friend: FRIEND, friendName: 'Gina Guest', kind: 'MONTHS' }] });
    bo.stub.on('GET', '/customers', { json: [{ id: { id: CLIENT }, closing: { by: 'CLIENT' } }, { id: { id: FRIEND } }] });
    expect((await get(dana, '/api/rewards')).body[0]).toMatchObject({ client: { id: CLIENT, former: true }, friend: { name: 'Gina Guest' } });
    expect(JSON.stringify((await get(dana, '/api/rewards')).body)).not.toContain('Alice');
    expect((await get(bo.as('fabien', { 'fabien-gerard': ['staff', 'owner'] }), '/api/rewards')).body[0].client.name).toBe('Alice Martin');
  });

  it('are nobody else’s', async () => {
    for (const cookie of [bo.as('lea', { 'fabien-gerard': ['coach'] }), bo.as('lucia', { 'lucia-nunez': ['staff', 'owner'] })]) {
      expect((await get(cookie, '/api/rewards')).status).toBe(403);
      expect((await get(cookie, '/api/reward-settings')).status).toBe(403);
      expect((await save(cookie, { forInvitations: true })).status).toBe(403);
    }
  });

  it('are the owner’s to decide', async () => {
    const settings = { forInvitations: true, forGifts: { [YEARLY]: 1 } };
    bo.stub.on('PUT', '/reward-settings', { json: settings });
    expect((await save(dana, settings)).status).toBe(403);
    for (const amount of [0, 1.5, '2', null]) expect((await save(owner, { forGifts: { [YEARLY]: amount } })).status).toBe(400);
    expect((await save(owner, { forGifts: { yearly: 1 } })).status).toBe(404);
    expect((await save(owner, { forGifts: [1] })).status).toBe(400);
    expect(bo.stub.received('PUT', '/reward-settings')).toHaveLength(0);
    expect((await save(owner, settings)).body).toEqual(settings);
    expect(bo.stub.received('PUT', '/reward-settings')[0].body).toEqual(settings);
  });

  it('say why the service refuses', async () => {
    bo.stub.on('PUT', '/reward-settings', { status: 422, json: { code: 'RewardInvalid', detail: 'This reward is not possible: at most 12 months.' } });
    const refused = await save(owner, { forGifts: { [YEARLY]: 13 } });
    expect([refused.status, refused.body.detail]).toEqual([422, 'This reward is not possible: at most 12 months.']);
  });
});
