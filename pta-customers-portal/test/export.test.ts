import { strFromU8, unzipSync } from 'fflate';
import request from 'supertest';
import { afterAll, beforeAll, beforeEach, describe, expect, it } from 'vitest';
import { exportPage } from '../src/export-page.ts';
import { LANGUAGES, TEXTS } from '../src/export-texts.ts';
import { ALICE, site, type Site } from './setup.ts';

const SPA = { 'X-PTA-Request': '1' };
const PASS = '50000000-0000-0000-0000-000000000001';
const COACH = 'c0000000-0000-0000-0000-000000000002';
const FRIEND = '20000000-0000-0000-0000-00000000000b';
const at = '2026-12-01T10:00:00Z';

describe('my data', () => {
  let s: Site;
  beforeAll(async () => { s = await site(); });
  afterAll(() => s.stub.close());
  const alice = {
    id: { id: ALICE }, firstName: { content: 'Alice' }, lastName: { content: '<script>alert(1)</script>' }, birth: { date: '1990-02-28' }, gender: 'FEMALE',
    email: { address: 'alice@example.ch' }, language: 'fr', notes: 'Pays late', delivery: { streetNo: 'Rue du Lac 3', zip: '1003', city: 'Lausanne', country: 'CH' },
  };
  const answers = {
    version: 1, submittedAt: at, goals: ['STRENGTH'], level: 'BEGINNER', equipment: ['NONE'], conditions: ['KNEE'], injuries: 'My knee & back', screening: { CHEST_PAIN: true },
    consent: { at, text: 'health-data-2026-12' }, review: { coach: COACH, at, notes: 'Lazy' },
  };
  beforeEach(() => {
    s.stub.reset();
    s.stub.on('GET', `/customers/${ALICE}`, { json: alice });
    s.stub.on('GET', `/customers/${ALICE}/subscriptions`, { json: [
      { id: { id: 'x' }, articleId: { id: PASS }, validity: { from: '2020-01-01', to: '2020-12-31' }, quota: { max: 10 }, credits: 0, offered: false, internal: 'secret' }] });
    s.stub.on('GET', `/customers/${ALICE}/subscription-requests`, { json: [{ id: 'r', articleId: PASS, requestedAt: at, status: 'CANCELLED' }] });
    s.stub.on('GET', '/gifts', { json: [{ id: 'g', address: 'bob@example.ch', message: 'Enjoy <3', item: { name: 'Card' }, createdAt: at, state: 'USED', customer: FRIEND, customerName: 'Robert Keller' }] });
    s.stub.on('GET', '/invitations', { json: [{ id: 'i', address: 'bob@example.ch', sentAt: at, state: 'USED', customer: FRIEND, customerName: 'Robert Keller' }] });
    s.stub.on('GET', '/rewards', { json: [{ id: 'w', source: 'GIFT', kind: 'SESSIONS', amount: 2, article: PASS, earnedAt: at, state: 'GIVEN', friend: FRIEND, friendName: 'Robert Keller' }] });
    s.stub.on('GET', `/participants/${ALICE}/bookings`, { json: [
      { id: 's', title: 'HIIT', day: '2026-11-12', start: '18:00:00', stop: '19:00:00', location: 'Studio B', participantBooking: 'DONE', bookedAt: at, attendance: 'NO_SHOW', instructor: 'Marco' }] });
    s.stub.on('GET', `/customers/${ALICE}/orders`, { json: [{ id: 'o', articleName: 'Card', amount: 22050, currency: 'chf', status: 'REFUNDED', createdAt: at, paidAt: at, refundedAt: at, lastError: 'boom' }] });
    s.stub.on('GET', `/customers/${ALICE}/anamnesis/history`, { json: [answers] });
    s.stub.on('GET', '/programs', { json: [{ id: 'p1', status: 'ARCHIVED' }, { id: 'p2', status: 'DRAFT', title: 'Not hers yet' }] });
    s.stub.on('GET', '/programs/p1', { json: {
      program: { title: 'Strong back', weeks: 6, status: 'ARCHIVED', author: COACH, sessions: [{ name: 'A', blocks: [{ exercise: 'e1', sets: 3, reps: 10 }, { exercise: 'gone', sets: 2, seconds: 30 }] }] },
      exercises: { e1: { name: { en: 'Squat', fr: 'Flexion' } } } } });
    s.stub.on('GET', '/articles', { json: [{ id: { id: PASS }, name: { content: 'Unlimited pass' }, translations: { fr: { name: 'Abonnement illimité' } } }] });
  });
  const ask = (lang = 'en') => request(s.app).get(`/api/me/export?lang=${lang}`).set('Cookie', s.alice).set(SPA).buffer(true)
    .parse((res, done) => { const parts: Buffer[] = []; res.on('data', (c) => parts.push(c)); res.on('end', () => done(null, Buffer.concat(parts))); });
  const open = async (lang?: string) => {
    const res = await ask(lang);
    expect(res.status).toBe(200);
    const files = unzipSync(res.body);
    return { res, page: strFromU8(files['my-data.html']), json: strFromU8(files['my-data.json']) };
  };

  it('holds everything, past things included, and is kept nowhere', async () => {
    const { res, json } = await open();
    expect(res.headers).toMatchObject({ 'content-type': 'application/zip', 'cache-control': 'no-store' });
    expect(res.headers['content-disposition']).toMatch(/^attachment; filename="my-data-fabien-gerard-\d{4}-\d\d-\d\d\.zip"$/);
    expect(s.stub.received('GET', `/participants/${ALICE}/bookings`)[0].query.get('from')).toBe('2000-01-01');
    expect(s.stub.received('GET', '/gifts')[0].query.get('giver')).toBe(ALICE);
    expect(s.stub.received('GET', '/invitations')[0].query.get('inviter')).toBe(ALICE);
    expect(s.stub.received('GET', '/rewards')[0].query.get('client')).toBe(ALICE);
    expect(JSON.parse(json)).toMatchObject({
      business: { id: 'fabien-gerard' }, profile: { birth: '1990-02-28', language: 'fr' },
      subscriptions: [{ article: 'Unlimited pass', to: '2020-12-31', sessionsLeft: 0 }], requests: [{ status: 'CANCELLED' }],
      sessions: [{ title: 'HIIT', attendance: 'NO_SHOW' }], payments: [{ amount: 220.5, currency: 'CHF', status: 'REFUNDED' }],
      gifts: [{ address: 'bob@example.ch', message: 'Enjoy <3' }], health: [{ injuries: 'My knee & back', reviewedAt: at }],
      programmes: [{ title: 'Strong back', sessions: [{ exercises: [{ names: { en: 'Squat' } }, { sets: 2 }] }] }],
    });
  });

  it('says that notes exist, not what they say, nor who somebody else is', async () => {
    const { page, json } = await open();
    expect(JSON.parse(json).notes).toEqual({ business: true, coaches: true });
    expect(page).toContain('Notes about you');
    for (const kept of ['Pays late', 'Lazy', 'Robert', FRIEND, COACH, 'Not hers yet', 'secret', 'boom']) {
      expect(page).not.toContain(kept);
      expect(json).not.toContain(kept);
    }
  });

  it('takes what the site writes itself for no note', async () => {
    s.stub.on('GET', `/customers/${ALICE}`, { json: { ...alice, notes: 'Signed up online' } });
    expect(JSON.parse((await open()).json).notes.business).toBe(false);
  });

  it('shows a name as text, whatever it holds', async () => {
    const { page } = await open();
    expect(page).not.toContain('<script');
    expect(page).toContain('Alice &lt;script&gt;alert(1)&lt;/script&gt;');
    expect(page).toContain('Enjoy &lt;3');
  });

  it('speaks the language asked for, else theirs', async () => {
    expect((await open('de')).page).toContain('<html lang="de">');
    const french = (await open('xx')).page;
    expect(french).toContain('<html lang="fr">');
    expect(french).toContain('Abonnement illimité');
    expect(french).toContain('Flexion');
  });

  it.each(['/articles', '/gifts', '/programs/p1', `/customers/${ALICE}/orders`, `/customers/${ALICE}/anamnesis/history`, `/participants/${ALICE}/bookings`])('is not given without %s', async (path) => {
    s.stub.on('GET', path, { status: 503 });
    const res = await ask();
    expect(res.status).toBeGreaterThanOrEqual(500);
    expect(res.headers['content-type']).toContain('json');
  });

  it('is theirs only, asked from the site', async () => {
    expect((await request(s.app).get('/api/me/export').set(SPA)).status).toBe(401);
    expect((await request(s.app).get('/api/me/export').set(SPA).set('Cookie', s.as('nobody'))).status).toBe(403);
    expect((await request(s.app).get('/api/me/export').set('Cookie', s.alice)).status).toBe(403);
  });

  it('stays theirs once the account is closed, until they are forgotten', async () => {
    s.stub.on('GET', `/customers/${ALICE}`, { json: { ...alice, closing: { by: 'OWNER', at } } });
    expect(JSON.parse((await open()).json).closed).toEqual({ by: 'OWNER', at });
    s.stub.on('GET', `/customers/${ALICE}`, { json: { id: { id: ALICE }, closing: { by: 'OWNER', at, erased: true } } });
    expect((await ask()).status).toBe(403);
  });

  it('has a word for everything, in every language', async () => {
    const data = JSON.parse((await open()).json);
    for (const l of LANGUAGES) {
      const page = exportPage(data, 'Fabien', l, new Date(at));
      expect(page, l).not.toMatch(/undefined|\{business}|\{date}|\[object|NaN|>(NO_SHOW|REFUNDED|GIVEN|CANCELLED|USED|STRENGTH)</);
      expect(Object.keys(TEXTS[l]).sort()).toEqual(Object.keys(TEXTS.en).sort());
    }
  });
});
