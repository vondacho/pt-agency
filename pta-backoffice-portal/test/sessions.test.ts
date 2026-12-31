import { plusDays, today } from '@pta/portal-kit';
import request from 'supertest';
import { afterAll, beforeAll, beforeEach, describe, expect, it } from 'vitest';
import { backOffice } from './setup.ts';

const SESSION = '00000000-0000-0000-0000-000000000002';
const HIIT = '10000000-0000-0000-0000-000000000002';
const MARCO = '60000000-0000-0000-0000-000000000002';
const STUDIO = '70000000-0000-0000-0000-000000000001';
const ALICE = '20000000-0000-0000-0000-00000000000a';
const BOB = '20000000-0000-0000-0000-00000000000b';
const CAROL = '20000000-0000-0000-0000-00000000000c';
let bo: Awaited<ReturnType<typeof backOffice>>;
let dana: string;
beforeAll(async () => {
  bo = await backOffice();
  dana = bo.as('dana', { 'fabien-gerard': ['staff'] });
});
afterAll(() => bo.stub.close());
beforeEach(() => bo.stub.reset());

function session(day: string) {
  return { id: SESSION, title: 'Small group HIIT', day, start: '18:00:00', stop: '19:00:00', location: 'Studio B', minSeats: 2,
    maxSeats: 5, bookedSeats: 1, availableSeats: 4, waitlisted: 1, confirmed: false, instructor: 'Marco Rossi' };
}
const send = (method: 'post' | 'put', path: string) => request(bo.app)[method](path).set('Cookie', dana).set('X-PTA-Request', '1');

describe('the sessions', () => {
  it('come with their form values and their bookings named', async () => {
    bo.stub.on('GET', `/sessions/${SESSION}/details`, { json: { session: session(plusDays(today(), 1)), articleId: HIIT,
      instructor: { id: MARCO, name: 'Marco Rossi' }, venue: { id: STUDIO, name: 'Operhythm studio' }, note: 'Core strength' } });
    bo.stub.on('GET', `/sessions/${SESSION}/bookings`, { json: [
      { session: { id: SESSION }, participant: { id: BOB }, status: 'WAITING', bookedAt: '2026-11-02T08:00:00Z' },
      { session: { id: SESSION }, participant: { id: ALICE }, status: 'DONE', bookedAt: '2026-11-01T08:00:00Z' },
      { session: { id: SESSION }, participant: { id: CAROL }, status: 'WAITING', bookedAt: '2026-11-01T09:00:00Z' }] });
    bo.stub.on('GET', '/customers', { json: [
      { id: { id: ALICE }, firstName: { content: 'Alice' }, lastName: { content: 'Martin' } },
      { id: { id: BOB }, firstName: { content: 'Bob' }, lastName: { content: 'Keller' }, email: { address: 'bob@example.ch' } },
      { id: { id: CAROL }, firstName: { content: 'Carol' }, lastName: { content: 'Weiss' } }] });
    const res = await request(bo.app).get(`/api/sessions/${SESSION}`).set('Cookie', dana);
    expect(res.status).toBe(200);
    expect(res.body).toMatchObject({ session: { title: 'Small group HIIT' }, articleId: HIIT, instructorId: MARCO, venueId: STUDIO,
      note: 'Core strength' });
    // the seats, then the waiting list first in first: Carol booked before Bob
    expect(res.body.bookings.map((b: any) => b.participantName)).toEqual(['Alice Martin', 'Carol Weiss', 'Bob Keller']);
    expect(res.body.bookings.map((b: any) => b.status)).toEqual(['DONE', 'WAITING', 'WAITING']);
    expect(res.body.bookings.map((b: any) => b.position)).toEqual([undefined, 1, 2]);
    // no e-mail address: to be called
    expect(res.body.bookings.map((b: any) => b.unreachable)).toEqual([true, true, undefined]);
  });

  // pta-booking tells of a client's appointment only to whoever asks for them all
  it('are shown when they are a client\'s appointment too', async () => {
    bo.stub.on('GET', `/sessions/${SESSION}/details`, { json: { session: { ...session(plusDays(today(), 1)), title: 'Personal training' }, articleId: HIIT } },
      { appointments: 'true' });
    bo.stub.on('GET', `/sessions/${SESSION}/bookings`, { json: [] });
    bo.stub.on('GET', '/customers', { json: [] });
    const res = await request(bo.app).get(`/api/sessions/${SESSION}`).set('Cookie', dana);
    expect(res.status).toBe(200);
    expect(res.body.session.title).toBe('Personal training');
  });

  it('are checked, then scheduled', async () => {
    const day = plusDays(today(), 10);
    bo.stub.on('POST', '/sessions', { status: 201, json: session(day) });
    const body = { articleId: HIIT, title: ' Small group HIIT ', day, start: '18:00:00', stop: '19:00:00', location: 'Studio B',
      minSeats: 2, maxSeats: 5, instructorId: MARCO, venueId: STUDIO, note: ' ' };
    const res = await send('post', '/api/sessions').send(body);
    expect(res.status).toBe(201);
    expect(res.body.id).toBe(SESSION);
    expect(bo.stub.received('POST', '/sessions')[0].body).toEqual({ articleId: HIIT, title: 'Small group HIIT', day, start: '18:00:00',
      stop: '19:00:00', location: 'Studio B', minSeats: 2, maxSeats: 5, instructorId: MARCO, venueId: STUDIO });
    const backwards = await send('post', '/api/sessions').send({ ...body, stop: '17:00:00' });
    expect(backwards.status).toBe(400);
    expect(backwards.body.detail).toBe('The session must end after it starts.');
  });

  it('relay the quota booking refuses, with its reason', async () => {
    bo.stub.on('PUT', `/sessions/${SESSION}`, { status: 409, type: 'application/problem+json', body: JSON.stringify({
      status: 409, code: 'QuotaBelowBookings', detail: 'Session x: 5 seats are booked, the quota (3) cannot go below.' }) });
    const res = await send('put', `/api/sessions/${SESSION}`).send({
      title: 'HIIT', day: '2026-12-01', start: '18:00:00', stop: '19:00:00', location: 'Studio B', maxSeats: 3 });
    expect(res.status).toBe(409);
    expect(res.body.detail).toBe('Session x: 5 seats are booked, the quota (3) cannot go below.');
  });

  it('are scheduled as a series at a venue, then changed or cancelled with the following ones', async () => {
    const day = plusDays(today(), 10);
    const days = [day, plusDays(day, 7)];
    bo.stub.on('POST', '/sessions/series', { status: 201, json: days.map(session) });
    const body = { articleId: HIIT, title: 'HIIT', start: '18:00:00', stop: '19:00:00', venueId: STUDIO };
    const res = await send('post', '/api/sessions/series').send({ ...body, days: [days[1], days[0], days[1]] });
    expect(res.status).toBe(201);
    expect(res.body).toHaveLength(2);
    expect(bo.stub.received('POST', '/sessions/series')[0].body).toEqual({ days, session: { ...body, day } });
    for (const wrong of [[], ['tomorrow'], [null], Array.from({ length: 105 }, (_, i) => plusDays(day, i))]) {
      expect((await send('post', '/api/sessions/series').send({ ...body, days: wrong })).status).toBe(400);
    }
    expect((await send('post', '/api/sessions/series').send({ ...body, venueId: null, days })).status).toBe(400);

    bo.stub.on('PUT', `/sessions/${SESSION}`, { json: session(day) });
    bo.stub.on('POST', `/sessions/${SESSION}/cancellation`, { status: 204 });
    expect((await send('put', `/api/sessions/${SESSION}?following=true`).send({ ...body, day })).status).toBe(200);
    expect(bo.stub.received('PUT', `/sessions/${SESSION}`)[0].query.get('following')).toBe('true');
    expect(bo.stub.received('PUT', `/sessions/${SESSION}`)[0].body.word).toBeUndefined();
    expect((await send('post', `/api/sessions/${SESSION}/cancellation?following=true`).send({ word: ' Sorry! ' })).status).toBe(204);
    const cancelled = bo.stub.received('POST', `/sessions/${SESSION}/cancellation`)[0];
    expect([cancelled.query.get('following'), cancelled.body.word]).toEqual(['true', 'Sorry!']);
  });

  it('say what is wrong with a word to the clients', async () => {
    const refused = { status: 400, json: { status: 400, code: 'WordInvalid', detail: 'The word to the clients is not valid: no links.' } };
    bo.stub.on('POST', `/sessions/${SESSION}/cancellation`, refused);
    bo.stub.on('PUT', `/sessions/${SESSION}`, refused);
    const word = 'See www.example.com';
    for (const res of [await send('post', `/api/sessions/${SESSION}/cancellation`).send({ word }),
      await send('put', `/api/sessions/${SESSION}`).send({ title: 'HIIT', day: '2026-12-01', start: '18:00', stop: '19:00', location: 'Studio B', word })]) {
      expect([res.status, res.body.code]).toEqual([400, 'WordInvalid']);
    }
    expect(bo.stub.received('PUT', `/sessions/${SESSION}`)[0].body.word).toBe(word);
  });

  it('are proposed instructors, rated by staff only', async () => {
    const proposals = [{ session: SESSION, candidates: [{ id: ALICE, name: 'Marco', rating: 4, sessions: 2 }] }];
    bo.stub.on('GET', '/sessions/proposals', { json: proposals });
    const res = await request(bo.app).get('/api/sessions/proposals?from=2027-01-04&to=2027-01-10').set('Cookie', dana);
    expect(res.body).toEqual(proposals);
    expect(bo.stub.received('GET', '/sessions/proposals')[0].query.get('to')).toBe('2027-01-10');

    const path = `/instructors/${ALICE}/ratings`;
    bo.stub.on('PUT', path, { json: { instructor: ALICE, scores: { [HIIT]: 4 } } });
    expect((await send('put', `/api${path}`).send({ scores: { [HIIT]: 4 } })).status).toBe(200);
    expect(bo.stub.received('PUT', path)[0].body).toEqual({ scores: { [HIIT]: 4 } });
    for (const scores of [undefined, [4], { [HIIT]: 6 }, { [HIIT]: 2.5 }, { [HIIT]: null }, { hiit: 4 }]) {
      expect((await send('put', `/api${path}`).send({ scores })).status).toBe(400);
    }
    const eve = bo.as('eve');
    expect((await request(bo.app).get('/api/ratings').set('Cookie', eve)).status).toBe(403);
  });

  it('get their instructor later, a busy one only when staff insist', async () => {
    const path = `/sessions/${SESSION}/instructor`;
    const clashes = [{ id: ALICE, title: 'Yoga', day: '2027-01-06', start: '18:00', stop: '19:00' }];
    bo.stub.on('PUT', path, { status: 409, json: { status: 409, code: 'InstructorBusy', detail: 'Busy.', clashes } });
    const busy = await send('put', `/api${path}?following=true`).send({ instructorId: ALICE });
    expect(busy.status).toBe(409);
    expect(busy.body).toMatchObject({ code: 'InstructorBusy', detail: 'Busy.', clashes });
    const asked = bo.stub.received('PUT', path)[0];
    expect(asked.body).toEqual({ instructorId: ALICE });
    expect([asked.query.get('following'), asked.query.get('refuseBusy')]).toEqual(['true', 'true']);

    bo.stub.reset();
    bo.stub.on('PUT', path, { json: [session('2027-01-06')] });
    expect((await send('put', `/api${path}?evenIfBusy=true`).send({ instructorId: ALICE })).status).toBe(200);
    expect(bo.stub.received('PUT', path)[0].query.get('refuseBusy')).toBe('false');
    expect((await send('put', `/api${path}`).send({ instructorId: 'marco' })).status).toBe(400);
  });

  it('get another coach with a word to the client of a personal training, unless it is refused', async () => {
    const path = `/sessions/${SESSION}/instructor`;
    bo.stub.on('PUT', path, { json: [session('2027-01-06')] });
    expect((await send('put', `/api${path}`).send({ instructorId: MARCO, word: ' Léa is ill ' })).status).toBe(200);
    expect(bo.stub.received('PUT', path)[0].body).toEqual({ instructorId: MARCO, word: 'Léa is ill' });

    for (const [status, code] of [[400, 'WordInvalid'], [409, 'BeingPaid']] as const) {
      bo.stub.reset();
      bo.stub.on('PUT', path, { status, json: { status, code, detail: 'Internal words.' } });
      const refused = await send('put', `/api${path}`).send({ instructorId: MARCO });
      expect([refused.status, refused.body.code]).toEqual([status, code]);
      expect(refused.body.detail).not.toBe('Internal words.');
    }
  });

  it('of a series come with the later ones', async () => {
    const day = plusDays(today(), 1);
    const later = '00000000-0000-0000-0000-000000000099';
    bo.stub.on('GET', `/sessions/${SESSION}/details`, { json: { session: { ...session(day), series: ALICE }, articleId: HIIT } });
    bo.stub.on('GET', `/sessions/${SESSION}/bookings`, { json: [] });
    bo.stub.on('GET', '/customers', { json: [] });
    bo.stub.on('GET', `/sessions/${SESSION}/following`, { json: [session(day), { ...session(plusDays(day, 7)), id: later }] });
    const res = await request(bo.app).get(`/api/sessions/${SESSION}`).set('Cookie', dana);
    expect(res.body.following).toEqual([{ id: later, day: plusDays(day, 7), booked: 2 }]);
  });

  it("of a period are listed in chronological order", async () => {
    const day = today();
    bo.stub.on('GET', '/sessions', { json: [session(day)] });
    const res = await request(bo.app).get(`/api/sessions?from=${day}`).set('Cookie', dana);
    expect(res.body[0].instructor).toBe('Marco Rossi');
    const asked = bo.stub.received('GET', '/sessions')[0].query;
    expect([asked.get('from'), asked.get('to')]).toEqual([day, plusDays(day, 6)]);
    expect((await request(bo.app).get(`/api/sessions?from=${day}&to=${plusDays(day, -1)}`).set('Cookie', dana)).status).toBe(400);
  });

  it('of a period come with the personal trainings, whose they are, and not where a client lives', async () => {
    const day = today();
    const training = { ...session(day), title: 'Personal training', people: 1, meetingUrl: 'https://meet.example/x' };
    bo.stub.on('GET', '/sessions', { json: [
      { ...training, id: ALICE, format: 'HOME', location: 'Rue du Lac 3, 1003', client: ALICE },
      { ...training, id: BOB, format: 'GYM', location: 'Operhythm studio', client: BOB },
      { ...training, id: CAROL, format: 'REMOTE', location: 'Online', client: CAROL },
      session(day)] }, { appointments: 'true' });
    bo.stub.on('GET', '/customers', { json: [
      { id: { id: ALICE }, firstName: { content: 'Alice' }, lastName: { content: 'Martin' } },
      { id: { id: BOB }, firstName: { content: 'Bob' }, lastName: { content: 'Keller' }, email: { address: 'bob@example.ch' } },
      { id: { id: CAROL }, firstName: { content: 'Carol' }, lastName: { content: 'Weiss' }, closing: { by: 'CLIENT' } }] });
    const list = await request(bo.app).get(`/api/sessions?from=${day}`).set('Cookie', dana);
    expect(list.body.map((s: any) => [s.clientName, s.location, s.clientFormer, s.clientUnreachable])).toEqual([
      ['Alice Martin', '', undefined, true], ['Bob Keller', 'Operhythm studio', undefined, undefined],
      [undefined, 'Online', true, undefined], [undefined, 'Studio B', undefined, undefined]]);
    expect(JSON.stringify(list.body)).not.toMatch(/Rue du Lac|meet\.example|Carol/);

    // the planning is there without the names too
    bo.stub.on('GET', '/customers', { status: 503 });
    const without = await request(bo.app).get(`/api/sessions?from=${day}`).set('Cookie', dana);
    expect([without.status, without.body.length, without.body[0].clientName]).toEqual([200, 4, undefined]);
  });
});
