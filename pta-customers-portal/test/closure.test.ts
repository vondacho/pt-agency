import request from 'supertest';
import { afterAll, beforeAll, beforeEach, describe, expect, it } from 'vitest';
import { ALICE, articles, site, type Site } from './setup.ts';

const SPA = { 'X-PTA-Request': '1' };
const CLOSURE = `/customers/${ALICE}/closure`;
const PASS = '50000000-0000-0000-0000-000000000004';
const HIIT = '10000000-0000-0000-0000-000000000002';

describe('closing the account', () => {
  let s: Site;
  beforeAll(async () => { s = await site(); });
  afterAll(() => s.stub.close());
  beforeEach(() => s.stub.reset());
  const closedBy = (by: string) => s.stub.on('GET', `/customers/${ALICE}`, { json: { closing: { by, at: '2026-12-01T10:00:00Z' } } });
  const situation = (more: object) => ({ json: { closed: false, settled: false, invitations: 1, keptUntil: '2028-12-30', subscriptions: [], ...more } });

  it('tells what is lost, the names in every language', async () => {
    s.stub.on('GET', '/articles', articles(() => [
      { id: { id: PASS }, name: { content: 'Card' }, profile: [] },
      { id: { id: HIIT }, name: { content: 'HIIT' }, translations: { fr: { name: 'HIIT en petit groupe' } }, profile: [] },
    ]));
    s.stub.on('GET', CLOSURE, situation({
      sessions: [{ article: HIIT, title: 'HIIT', start: '2027-01-04T18:00:00', stop: '2027-01-04T19:00:00', given: 'PASS' },
        { article: HIIT, title: 'HIIT with Marco', start: '2027-01-05T18:00:00', stop: '2027-01-05T19:00:00', given: 'TOO_LATE' }],
      subscriptions: [{ articleId: { id: PASS }, validity: { to: '2027-06-30' }, quota: { max: 10 }, credits: 6 }],
    }));
    const { status, body } = await request(s.app).get('/api/me/closure').set('Cookie', s.alice);
    expect(status).toBe(200);
    expect(body).toMatchObject({ closed: false, keptUntil: '2028-12-30', invitations: 1, subscriptions: [{ name: 'Card', to: '2027-06-30', sessions: 6 }] });
    expect(body.sessions.map((x: { given: string }) => x.given)).toEqual(['PASS', 'TOO_LATE']);
    // a title of the session's own is no article's name
    expect(body.sessions[1].titles).toBeUndefined();
  });

  it('says so when the planning does not answer', async () => {
    s.stub.on('GET', CLOSURE, situation({}));
    expect((await request(s.app).get('/api/me/closure').set('Cookie', s.alice)).body).not.toHaveProperty('sessions');
  });

  it('is closed by the client, from the site only', async () => {
    s.stub.on('POST', CLOSURE, situation({ closed: true, by: 'CLIENT' }));
    expect((await request(s.app).post('/api/me/closure').set('Cookie', s.alice)).status).toBe(403);
    expect(s.stub.received('POST', CLOSURE)).toHaveLength(0);
    expect((await request(s.app).post('/api/me/closure').set('Cookie', s.alice).set(SPA)).body.closed).toBe(true);
    expect(s.stub.received('POST', CLOSURE)[0].body).toEqual({ by: 'CLIENT' });
  });

  it('leaves them nobody here until it is opened again', async () => {
    closedBy('CLIENT');
    expect((await request(s.app).get('/api/me').set('Cookie', s.alice)).body).toMatchObject({ authenticated: true, linked: false, closed: 'CLIENT', newcomer: false });
  });

  it.each([['put', '/api/me/training-profile'], ['post', '/api/sessions/ec000000-0000-0000-0000-000000000001/booking'], ['put', '/api/me/profile/contact'],
    ['post', '/api/me/payments']] as const)('refuses to %s %s', async (method, path) => {
    closedBy('CLIENT');
    const refused = await request(s.app)[method](path).set('Cookie', s.alice).set(SPA).send({});
    expect(refused.status).toBe(409);
    expect(refused.body.code).toBe('AccountClosed');
  });

  it('is forgotten long after: they are anyone new, who may sign up', async () => {
    s.stub.on('GET', `/customers/${ALICE}`, { json: { closing: { by: 'OWNER', at: '2024-12-01T10:00:00Z', erased: true } } });
    const me = (await request(s.app).get('/api/me').set('Cookie', s.alice)).body;
    expect(me).toMatchObject({ authenticated: true, linked: false, newcomer: true });
    expect(me).not.toHaveProperty('closed');
    const refused = await request(s.app).put('/api/me/training-profile').set('Cookie', s.alice).set(SPA).send({});
    expect([refused.status, refused.body.code]).toEqual([403, 'NotLinked']);
  });

  it('is opened again by the client, unless the business closed it', async () => {
    closedBy('CLIENT');
    s.stub.on('DELETE', CLOSURE, { status: 204 });
    expect((await request(s.app).delete('/api/me/closure').set('Cookie', s.alice).set(SPA)).status).toBe(204);
    expect(s.stub.received('DELETE', CLOSURE)[0].query.get('by')).toBe('CLIENT');
    s.stub.on('DELETE', CLOSURE, { status: 409, json: { code: 'ClosedByBusiness' } });
    const refused = await request(s.app).delete('/api/me/closure').set('Cookie', s.alice).set(SPA);
    expect(refused.status).toBe(409);
    expect(refused.body.code).toBe('ClosedByBusiness');
  });
});
