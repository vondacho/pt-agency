import { randomUUID } from 'node:crypto';
import request from 'supertest';
import { afterAll, beforeAll, beforeEach, describe, expect, it } from 'vitest';
import { ALICE, site, type Site } from './setup.ts';

const CARD = randomUUID();

/** The link of a gift. Taking it when registering: signup.test.ts. */
describe('a gift’s link', () => {
  let s: Site;
  beforeAll(async () => { s = await site(); });
  afterAll(() => s.stub.close());
  beforeEach(() => s.stub.reset());
  const post = (path: string, cookie?: string, header = '1', body: object = { token: 'the-token' }) => {
    const r = request(s.app).post(path).set('X-PTA-Request', header);
    return (cookie ? r.set('Cookie', cookie) : r).send(body);
  };

  it('shows anyone who has it what it gives', async () => {
    const item = { article: CARD, name: 'Carte 10', duration: 'P3M', sessions: 10 };
    s.stub.on('POST', '/gifts/lookup', { json: { state: 'SENT', giver: 'Lia', language: 'de', message: 'Bravo', item, expiresAt: '2027-12-01T10:00:00Z' } });
    s.stub.on('GET', `/articles/${CARD}`, { json: { id: { id: CARD }, name: { content: 'Carte 10' }, translations: { de: { name: 'Zehnerkarte' } } } });
    expect((await post('/api/gifts/lookup')).body).toMatchObject({ state: 'SENT', giver: 'Lia', language: 'de', message: 'Bravo',
      item: { name: 'Carte 10', names: { de: 'Zehnerkarte' }, duration: 'P3M', sessions: 10 } });
    s.stub.on('GET', `/articles/${CARD}`, { status: 404, json: {} });
    expect((await post('/api/gifts/lookup')).body.item).toEqual({ name: 'Carte 10', duration: 'P3M', sessions: 10 });

    expect((await post('/api/gifts/lookup', undefined, '')).status).toBe(403);
    expect((await post('/api/gifts/lookup', undefined, '1', {})).status).toBe(400);
    s.stub.on('POST', '/gifts/lookup', { status: 404, json: {} });
    expect((await post('/api/gifts/lookup')).body).toEqual({ state: 'UNKNOWN' });
    s.stub.on('POST', '/gifts/lookup', { status: 500, json: {} });
    expect((await post('/api/gifts/lookup')).status).toBe(502);
  });

  it('is taken by a participant, for themselves', async () => {
    s.stub.on('POST', '/gifts/acceptance', { json: { state: 'USED' } });
    expect((await post('/api/me/gift')).status).toBe(401);
    expect((await post('/api/me/gift', s.as('erin'))).status).toBe(403);
    expect((await post('/api/me/gift', s.alice, '')).status).toBe(403);
    expect(s.stub.received('POST', '/gifts/acceptance')).toHaveLength(0);
    expect((await post('/api/me/gift', s.alice, '1', { token: 'the-token', customer: randomUUID() })).body).toEqual({ gift: 'GIVEN' });
    expect(s.stub.received('POST', '/gifts/acceptance')[0].body).toEqual({ token: 'the-token', customer: ALICE });

    s.stub.on('POST', '/gifts/acceptance', { status: 409, json: { code: 'GiftNotOpen' } });
    expect((await post('/api/me/gift', s.alice)).body).toEqual({ gift: 'REFUSED' });
    s.stub.on('POST', '/gifts/acceptance', { status: 502, json: {} });
    expect((await post('/api/me/gift', s.alice)).body).toEqual({ gift: 'FAILED' });
  });
});
