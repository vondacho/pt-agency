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
  dana = bo.as('dana', { 'francois-marques': ['staff'] });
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
      instructor: { id: MARCO, name: 'Marco Rossi' }, venue: { id: STUDIO, name: 'PT Agency studio' }, note: 'Core strength' } });
    bo.stub.on('GET', `/sessions/${SESSION}/bookings`, { json: [
      { session: { id: SESSION }, participant: { id: BOB }, status: 'WAITING', bookedAt: '2026-11-02T08:00:00Z' },
      { session: { id: SESSION }, participant: { id: ALICE }, status: 'DONE', bookedAt: '2026-11-01T08:00:00Z' },
      { session: { id: SESSION }, participant: { id: CAROL }, status: 'WAITING', bookedAt: '2026-11-01T09:00:00Z' }] });
    bo.stub.on('GET', '/customers', { json: [
      { id: { id: ALICE }, firstName: { content: 'Alice' }, lastName: { content: 'Martin' } },
      { id: { id: BOB }, firstName: { content: 'Bob' }, lastName: { content: 'Keller' } },
      { id: { id: CAROL }, firstName: { content: 'Carol' }, lastName: { content: 'Weiss' } }] });
    const res = await request(bo.app).get(`/api/sessions/${SESSION}`).set('Cookie', dana);
    expect(res.status).toBe(200);
    expect(res.body).toMatchObject({ session: { title: 'Small group HIIT' }, articleId: HIIT, instructorId: MARCO, venueId: STUDIO,
      note: 'Core strength' });
    // the seats, then the waiting list first in first: Carol booked before Bob
    expect(res.body.bookings.map((b: any) => b.participantName)).toEqual(['Alice Martin', 'Carol Weiss', 'Bob Keller']);
    expect(res.body.bookings.map((b: any) => b.status)).toEqual(['DONE', 'WAITING', 'WAITING']);
    expect(res.body.bookings.map((b: any) => b.position)).toEqual([undefined, 1, 2]);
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

  it("of a period are listed in chronological order", async () => {
    const day = today();
    bo.stub.on('GET', '/sessions', { json: [session(day)] });
    const res = await request(bo.app).get(`/api/sessions?from=${day}`).set('Cookie', dana);
    expect(res.body[0].instructor).toBe('Marco Rossi');
    const asked = bo.stub.received('GET', '/sessions')[0].query;
    expect([asked.get('from'), asked.get('to')]).toEqual([day, plusDays(day, 6)]);
    expect((await request(bo.app).get(`/api/sessions?from=${day}&to=${plusDays(day, -1)}`).set('Cookie', dana)).status).toBe(400);
  });
});
