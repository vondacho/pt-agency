import { plusDays, today } from '@pta/portal-kit';
import type { Recorded, Reply } from '@pta/portal-kit/testing';
import request from 'supertest';
import { afterAll, beforeAll, beforeEach, describe, expect, it } from 'vitest';
import { LEA, LEA_HERE, MARCO, workspace, type Workspace } from './setup.ts';

const DAY = plusDays(today(), -1);
const SESSION = '01000000-0000-0000-0000-000000000003';
const CAMILLE = '21000000-0000-0000-0000-000000000001';
const LUCIA_COACH = { 'lucia-nunez': ['coach'] };
let ws: Workspace;
beforeAll(async () => { ws = await workspace(); });
afterAll(() => ws.stub.close());

/** A reply for the business's calls only (X-PTA-Tenant), else 404. */
const of = (business: string, reply: Reply) => (r: Recorded): Reply => (r.headers['x-pta-tenant'] === business ? reply : { status: 404 });
const put = (path: string, cookie: string) => request(ws.app).put(path).set('Cookie', cookie).set('X-PTA-Request', '1');

/** The coach's day in the business: their sessions with who comes, nobody else's. */
describe('the agenda', () => {
  beforeEach(() => {
    ws.stub.reset();
    ws.stub.on('GET', '/platform/instructors', { json: [{ business: 'lucia-nunez', id: LEA_HERE, name: 'Léa Dubois' }] }, { account: LEA });
    ws.stub.on('GET', '/platform/instructors', { json: [] }, { account: MARCO });
    ws.stub.on('GET', '/sessions', { json: [
      { id: SESSION, title: 'Zumba Gold', day: DAY, start: '10:00:00', stop: '11:00:00', location: 'Salle de danse', minSeats: 3,
        maxSeats: 15, bookedSeats: 2, waitlisted: 1, confirmed: false, instructor: 'Léa Dubois' },
      { id: '01000000-0000-0000-0000-000000000009', title: 'Zumba Gold', day: DAY, start: '08:00:00', stop: '09:00:00',
        location: 'Salle de danse', bookedSeats: 0, waitlisted: 0, confirmed: true }] }, { instructor: LEA_HERE });
    ws.stub.on('GET', `/sessions/${SESSION}/bookings`, { json: [
      { participant: { id: '21000000-0000-0000-0000-000000000003' }, status: 'WAITING' },
      { participant: { id: CAMILLE }, status: 'PREBOOKED', attendance: 'NO_SHOW' },
      { participant: { id: '21000000-0000-0000-0000-000000000002' }, status: 'DONE' }] });
    ws.stub.on('GET', '/sessions/01000000-0000-0000-0000-000000000009/bookings', { json: [] });
    ws.stub.on('GET', `/customers/${CAMILLE}`, { json: { id: { id: CAMILLE }, firstName: { content: 'Camille' },
      lastName: { content: 'Roux' }, email: { address: 'camille@example.ch' }, phone: { number: '+41 79 000 00 01' }, notes: 'Knee: no jumps' } });
    ws.stub.on('GET', '/customers/21000000-0000-0000-0000-000000000002', { json: {
      id: { id: '21000000-0000-0000-0000-000000000002' }, firstName: { content: 'Sofia' }, lastName: { content: 'Mendes' } } });
  });

  it('no longer tells who closed their account', async () => {
    ws.stub.on('GET', `/customers/${CAMILLE}`, { json: { id: { id: CAMILLE }, firstName: { content: 'Camille' }, lastName: { content: 'Roux' },
      email: { address: 'camille@example.ch' }, notes: 'Knee: no jumps', closing: { by: 'CLIENT' } } });
    const { body } = await request(ws.app).get(`/api/agenda?day=${DAY}`).set('Cookie', ws.as(LEA, LUCIA_COACH, { name: 'Léa Dubois' }));
    expect(body.sessions[1].participants.find((p: any) => p.id === CAMILLE)).toEqual({ id: CAMILLE, former: true, status: 'PREBOOKED', attendance: 'NO_SHOW' });
  });

  it('shows the coach their sessions of the day with who comes', async () => {
    const res = await request(ws.app).get(`/api/agenda?day=${DAY}`).set('Cookie', ws.as(LEA, LUCIA_COACH, { name: 'Léa Dubois' }));
    expect(res.status).toBe(200);
    expect(res.body.day).toBe(DAY);
    expect(res.body.instructor.id).toBe(LEA_HERE);
    // in their order
    expect(res.body.sessions.map((s: any) => s.start)).toEqual(['08:00:00', '10:00:00']);
    expect(res.body.sessions[0].participants).toEqual([]);
    // booked first, then the waiting list; one pta-customer cannot tell about keeps its booking
    const who = res.body.sessions[1].participants;
    expect(who.map((p: any) => p.name)).toEqual(['Camille Roux', 'Sofia Mendes', undefined]);
    expect(who.map((p: any) => p.status)).toEqual(['PREBOOKED', 'DONE', 'WAITING']);
    expect(who[0]).toMatchObject({ phone: '+41 79 000 00 01', notes: 'Knee: no jumps', attendance: 'NO_SHOW' });
    // a past day: both have started
    expect(res.body.sessions.map((s: any) => s.started)).toEqual([true, true]);
    // the business's sessions of this coach only, appointments included
    const asked = ws.stub.received('GET', '/sessions')[0];
    expect(Object.fromEntries(asked.query)).toEqual({ instructor: LEA_HERE, from: DAY, to: DAY, appointments: 'true' });
    expect(asked.headers['x-pta-tenant']).toBe('lucia-nunez');
    expect(ws.stub.received('GET', `/customers/${CAMILLE}`)[0].headers['x-pta-tenant']).toBe('lucia-nunez');
  });

  it('tells what maps are drawn with', async () => {
    const map = await request(ws.app).get('/api/map').set('Cookie', ws.as(LEA, LUCIA_COACH));
    expect(map.body).toMatchObject({ tiles: expect.stringContaining('geo.admin.ch'), countries: ['CH', 'LI'] });
  });

  it('tells where a session is, and still answers when the venues cannot be read', async () => {
    const at = (venue?: string) => ({ id: '01000000-0000-0000-0000-000000000009', title: 'Zumba Gold', day: DAY, start: '08:00:00', stop: '09:00:00',
      location: 'Salle de danse', venue });
    const venue = { name: 'Salle de danse', address: 'Rue 1, Lausanne', accessNotes: 'First floor', position: { latitude: 46.5, longitude: 6.6 }, country: 'CH' };
    ws.stub.on('GET', '/sessions', { json: [at('v1'), at('gone'), at()] }, { instructor: LEA_HERE });
    ws.stub.on('GET', '/venues', of('lucia-nunez', { json: [{ id: 'v1', ...venue }] }));
    const day = () => request(ws.app).get(`/api/agenda?day=${DAY}`).set('Cookie', ws.as(LEA, LUCIA_COACH));
    expect((await day()).body.sessions.map((s: any) => s.venue)).toEqual([venue, undefined, undefined]);
    expect(ws.stub.received('GET', '/venues')).toHaveLength(1);
    ws.stub.on('GET', '/venues', { status: 503 });
    const res = await day();
    expect(res.status).toBe(200);
    expect(res.body.sessions[0].location).toBe('Salle de danse');
    expect(res.body.sessions[0].venue).toBeUndefined();
  });

  it('names the coach as an instructor of the business', async () => {
    const me = await request(ws.app).get('/api/me').set('Cookie', ws.as(LEA, LUCIA_COACH));
    expect(me.body).toMatchObject({ coach: true, instructor: { id: LEA_HERE } });
  });

  it('is empty for a coach of another business', async () => {
    const marco = ws.as(MARCO, LUCIA_COACH);
    const me = await request(ws.app).get('/api/me').set('Cookie', marco);
    expect(me.body.coach).toBe(true);
    expect(me.body.instructor).toBeUndefined();
    const agenda = await request(ws.app).get(`/api/agenda?day=${DAY}`).set('Cookie', marco);
    expect(agenda.status).toBe(200);
    expect(agenda.body.instructor).toBeUndefined();
    expect(agenda.body.sessions).toEqual([]);
    expect(ws.stub.received('GET', '/sessions')).toHaveLength(0);
  });

  it('is of today by default', async () => {
    expect((await request(ws.app).get('/api/agenda').set('Cookie', ws.as(LEA, LUCIA_COACH))).body.day).toBe(today());
  });

  const leads = (instructor: string) => ws.stub.on('GET', `/sessions/${SESSION}/details`,
    { json: { session: { id: SESSION, title: 'Zumba Gold' }, instructor: { id: instructor, name: 'x' } } }, { appointments: 'true' });
  it('tells what a session needs, and passes on what the coach found, for their own sessions only', async () => {
    const mats = '80000000-0000-0000-0000-000000000001';
    const path = `/api/agenda/sessions/${SESSION}`;
    const details = (instructor: string) => ws.stub.on('GET', `/sessions/${SESSION}/details`, of('lucia-nunez', { json: { instructor: { id: instructor } } }));
    details(LEA_HERE);
    ws.stub.on('GET', `/equipment-needs/sessions/${SESSION}`, of('lucia-nunez', { json: [{ equipment: mats, name: 'Mats', quantity: 12 }] }));
    ws.stub.on('GET', '/equipment', of('lucia-nunez', { json: [
      { id: mats, name: 'Mats', archived: false, stock: [{ health: 'GOOD', quantity: 14 }] }, { id: 'old', name: 'Old', archived: true, stock: [] }] }));
    ws.stub.on('POST', '/equipment-reports', of('lucia-nunez', { status: 201, json: { id: 'r1' } }));
    const lea = ws.as(LEA, LUCIA_COACH, { name: 'Léa Dubois', given_name: 'Léa' });
    const read = (cookie: string) => request(ws.app).get(`${path}/equipment`).set('Cookie', cookie);
    const report = (cookie: string, body: object) => request(ws.app).post(`${path}/equipment-reports`).set('Cookie', cookie).set('X-PTA-Request', '1').send(body);
    const torn = { equipment: mats, problem: 'DAMAGED', quantity: 2, note: ' Torn ' };
    expect((await read(lea)).body).toEqual({ needed: [{ id: mats, name: 'Mats', quantity: 12 }], kinds: [{ id: mats, name: 'Mats' }] });
    expect((await report(lea, { ...torn, by: { role: 'OWNER', id: 'x' }, session: 'other' })).status).toBe(201);
    expect(ws.stub.received('POST', '/equipment-reports')[0].body)
      .toEqual({ equipment: mats, session: SESSION, problem: 'DAMAGED', quantity: 2, note: 'Torn', by: { role: 'COACH', id: LEA, name: 'Léa' } });
    for (const wrong of [{ quantity: 0 }, { quantity: '2' }, { problem: 'STOLEN' }, { equipment: null }]) {
      expect((await report(lea, { ...torn, ...wrong })).status).toBe(400);
    }
    // another coach's
    details('60000000-0000-0000-0000-000000000099');
    expect((await read(lea)).status).toBe(404);
    expect((await report(lea, torn)).status).toBe(404);
    expect(ws.stub.received('POST', '/equipment-reports')).toHaveLength(1);
  });

  const attendance = `/api/agenda/sessions/${SESSION}/participants/${CAMILLE}/attendance`;

  it('lets the coach tell who came to their session', async () => {
    leads(LEA_HERE);
    ws.stub.on('PUT', `/sessions/${SESSION}/bookings/${CAMILLE}/attendance`, { json: {
      participant: { id: CAMILLE }, status: 'DONE', attendance: 'ATTENDED' } });
    const res = await put(attendance, ws.as(LEA, LUCIA_COACH)).send({ attendance: 'ATTENDED' });
    expect(res.status).toBe(200);
    expect(res.body.attendance).toBe('ATTENDED');
    const told = ws.stub.received('PUT', `/sessions/${SESSION}/bookings/${CAMILLE}/attendance`)[0];
    expect(told.body).toEqual({ attendance: 'ATTENDED' });
    expect(told.headers['x-pta-tenant']).toBe('lucia-nunez');
  });

  it("is not told for another coach's session, nor before it starts", async () => {
    const lea = ws.as(LEA, LUCIA_COACH);
    leads('61000000-0000-0000-0000-000000000001');
    expect((await put(attendance, lea).send({ attendance: 'ATTENDED' })).status).toBe(404);
    expect(ws.stub.received('PUT', `/sessions/${SESSION}/bookings/${CAMILLE}/attendance`)).toHaveLength(0);
    leads(LEA_HERE);
    ws.stub.on('PUT', `/sessions/${SESSION}/bookings/${CAMILLE}/attendance`, { status: 422, type: 'application/problem+json',
      body: JSON.stringify({ status: 422, detail: 'Session has not started yet: who came is told once it has.' }) });
    const early = await put(attendance, lea).send({ attendance: 'ATTENDED' });
    expect(early.status).toBe(422);
    expect(early.body.detail).toContain('not started');
    // a state-changing call without the SPA's header
    expect((await request(ws.app).put(attendance).set('Cookie', lea).send({ attendance: 'ATTENDED' })).status).toBe(403);
  });
});

/**
 * One coach, several businesses: Léa coaches at Lucia's (the workspace's business in the tests) and at Fabien's. Her
 * agenda holds both businesses' sessions, each asked of its own business, in their order.
 */
describe('the agenda across businesses', () => {
  const AT_FABIEN = '60000000-0000-0000-0000-000000000001';
  const ZUMBA = SESSION;
  const HIIT = '00000000-0000-0000-0000-000000000011';
  const NORA = '20000000-0000-0000-0000-000000000001';
  const BOTH = { 'lucia-nunez': ['coach'], 'fabien-gerard': ['coach'] };
  const session = (id: string, title: string, start: string, stop: string) =>
    ({ id, title, day: DAY, start, stop, bookedSeats: 1, waitlisted: 0, confirmed: true });
  beforeEach(() => {
    ws.stub.reset();
    // where Léa coaches: pta-booking's query across businesses
    ws.stub.on('GET', '/platform/instructors', { json: [
      { business: 'fabien-gerard', id: AT_FABIEN, name: 'Léa Dubois' }, { business: 'lucia-nunez', id: LEA_HERE, name: 'Léa Dubois' }] },
    { account: LEA });
    ws.stub.on('GET', '/sessions', of('lucia-nunez', { json: [session(ZUMBA, 'Zumba Gold', '10:00:00', '11:00:00')] }), { instructor: LEA_HERE });
    ws.stub.on('GET', '/sessions', of('fabien-gerard', { json: [session(HIIT, 'Small group HIIT', '07:00:00', '08:00:00')] }), { instructor: AT_FABIEN });
    ws.stub.on('GET', `/sessions/${ZUMBA}/bookings`, of('lucia-nunez', { json: [] }));
    ws.stub.on('GET', `/sessions/${HIIT}/bookings`, of('fabien-gerard', { json: [{ participant: { id: NORA }, status: 'DONE' }] }));
    ws.stub.on('GET', `/customers/${NORA}`, of('fabien-gerard', { json: { firstName: { content: 'Nora' }, lastName: { content: 'Fischer' } } }));
    ws.stub.on('GET', '/tenants/fabien-gerard', { json: { id: 'fabien-gerard', name: 'Fabien Gérard' } });
  });

  it('spans every business the coach coaches for', async () => {
    const lea = ws.as(LEA, BOTH);
    const res = await request(ws.app).get(`/api/agenda?day=${DAY}`).set('Cookie', lea);
    expect(res.status).toBe(200);
    expect(res.body.instructor.id).toBe(LEA_HERE);
    expect(res.body.businesses.map((b: any) => b.id)).toEqual(['lucia-nunez', 'fabien-gerard']);
    expect(res.body.businesses.map((b: any) => b.name)).toEqual(['lucia-nunez', 'Fabien Gérard']);
    expect(res.body.sessions.map((s: any) => s.title)).toEqual(['Small group HIIT', 'Zumba Gold']);
    expect(res.body.sessions.map((s: any) => s.business.id)).toEqual(['fabien-gerard', 'lucia-nunez']);
    expect(res.body.sessions[0].participants.map((p: any) => p.name)).toEqual(['Nora Fischer']);
    const me = await request(ws.app).get('/api/me').set('Cookie', lea);
    expect(me.body.businesses.map((b: any) => b.id)).toEqual(['lucia-nunez', 'fabien-gerard']);
  });

  it('leaves out a business which took the role away, though its instructor still names them', async () => {
    const res = await request(ws.app).get(`/api/agenda?day=${DAY}`).set('Cookie', ws.as(LEA, { 'lucia-nunez': ['coach'], 'fabien-gerard': ['staff'] }));
    expect(res.body.businesses.map((b: any) => b.id)).toEqual(['lucia-nunez']);
    expect(ws.stub.received('GET', '/sessions').map((r) => r.headers['x-pta-tenant'])).toEqual(['lucia-nunez']);
  });

  it('gives the week and month views every business\'s sessions over the days, without who comes', async () => {
    const lea = ws.as(LEA, BOTH);
    const to = plusDays(DAY, 6);
    const res = await request(ws.app).get(`/api/agenda/calendar?from=${DAY}&to=${to}`).set('Cookie', lea);
    expect(res.status).toBe(200);
    expect(res.body).toMatchObject({ from: DAY, to });
    expect(res.body.businesses.map((b: any) => b.id)).toEqual(['lucia-nunez', 'fabien-gerard']);
    // by day and start, each with its business, nobody's name
    expect(res.body.sessions.map((s: any) => [s.day, s.start, s.title, s.business.id])).toEqual([
      [DAY, '07:00:00', 'Small group HIIT', 'fabien-gerard'], [DAY, '10:00:00', 'Zumba Gold', 'lucia-nunez']]);
    expect(res.body.sessions[0].participants).toBeUndefined();
    expect(ws.stub.requests.filter((r) => r.path.endsWith('/bookings'))).toHaveLength(0);
    // each business asked for the range, its own instructor's sessions, appointments included
    const asked = ws.stub.received('GET', '/sessions').map((r) => [r.headers['x-pta-tenant'], Object.fromEntries(r.query)]);
    expect(asked).toEqual([
      ['lucia-nunez', { from: DAY, to, instructor: LEA_HERE, appointments: 'true' }],
      ['fabien-gerard', { from: DAY, to, instructor: AT_FABIEN, appointments: 'true' }]]);
  });

  it('is a week by default and at most six weeks', async () => {
    const lea = ws.as(LEA, BOTH);
    const week = await request(ws.app).get('/api/agenda/calendar').set('Cookie', lea);
    expect(week.status).toBe(200);
    expect(new Date(`${week.body.from}T12:00:00`).getDay()).toBe(1);
    expect(week.body.to).toBe(plusDays(week.body.from, 6));
    expect((await request(ws.app).get(`/api/agenda/calendar?from=${DAY}&to=${plusDays(DAY, 41)}`).set('Cookie', lea)).status).toBe(200);
    expect((await request(ws.app).get(`/api/agenda/calendar?from=${DAY}&to=${plusDays(DAY, 42)}`).set('Cookie', lea)).status).toBe(400);
    expect((await request(ws.app).get(`/api/agenda/calendar?from=${DAY}&to=${plusDays(DAY, -1)}`).set('Cookie', lea)).status).toBe(400);
  });

  it("tells who came to the session's business", async () => {
    const lea = ws.as(LEA, BOTH);
    ws.stub.on('GET', `/sessions/${HIIT}/details`, of('fabien-gerard', { json: { session: { id: HIIT }, instructor: { id: AT_FABIEN, name: 'Léa' } } }));
    ws.stub.on('PUT', `/sessions/${HIIT}/bookings/${NORA}/attendance`, of('fabien-gerard', { json: {
      participant: { id: NORA }, status: 'DONE', attendance: 'ATTENDED' } }));
    const path = `/api/agenda/sessions/${HIIT}/participants/${NORA}/attendance`;
    const res = await put(`${path}?business=fabien-gerard`, lea).send({ attendance: 'ATTENDED' });
    expect(res.status).toBe(200);
    expect(res.body.attendance).toBe('ATTENDED');
    // a business she does not coach for
    expect((await put(`${path}?business=elsewhere`, lea).send({ attendance: 'ATTENDED' })).status).toBe(404);
    expect(ws.stub.requests.filter((r) => r.method === 'PUT' && r.path.endsWith('/attendance'))).toHaveLength(1);
  });

  it('does not let in here a coach of another business', async () => {
    const lea = ws.as(LEA, { 'fabien-gerard': ['coach'] });
    // her agenda is at her businesses' workspaces
    expect((await request(ws.app).get(`/api/agenda?day=${DAY}`).set('Cookie', lea)).status).toBe(403);
    expect((await request(ws.app).get('/api/me').set('Cookie', lea)).body.coach).toBe(false);
  });
});

/** The coach's availability for appointments, in the business: their own only. */
describe('the availability', () => {
  const AVAILABILITY = {
    week: [{ day: 'MONDAY', from: '07:00:00', to: '12:00:00', formats: [] }, { day: 'SATURDAY', from: '09:00:00', to: '13:00:00', formats: ['HOME', 'GYM'] }],
    daysOff: [{ from: '2026-12-24', to: '2026-12-26', note: 'Christmas' }],
    bufferMinutes: 30, noticeMinutes: 720, stepMinutes: 30, homeAreas: ['10'],
  };
  const PATH = `/instructors/${LEA_HERE}/availability`;
  beforeEach(() => {
    ws.stub.reset();
    ws.stub.on('GET', '/platform/instructors', { json: [{ business: 'lucia-nunez', id: LEA_HERE, name: 'Léa Dubois' }] }, { account: LEA });
    ws.stub.on('GET', '/platform/instructors', { json: [] }, { account: MARCO });
  });

  it('is read and changed by the coach', async () => {
    const lea = ws.as(LEA, LUCIA_COACH);
    ws.stub.on('GET', PATH, { json: AVAILABILITY });
    const res = await request(ws.app).get('/api/availability').set('Cookie', lea);
    expect(res.status).toBe(200);
    expect(res.body.week.map((h: any) => h.day)).toEqual(['MONDAY', 'SATURDAY']);
    expect(res.body).toMatchObject({ daysOff: [{ note: 'Christmas' }], noticeMinutes: 720 });
    ws.stub.on('PUT', PATH, { json: AVAILABILITY });
    expect((await put('/api/availability', lea).send(AVAILABILITY)).status).toBe(200);
    const sent = ws.stub.received('PUT', PATH)[0];
    expect(sent.body).toEqual(AVAILABILITY);
    expect(sent.headers['x-pta-tenant']).toBe('lucia-nunez');
  });

  it('is none when not defined yet, and refused with why when invalid', async () => {
    const lea = ws.as(LEA, LUCIA_COACH);
    ws.stub.on('GET', PATH, { status: 404 });
    const none = await request(ws.app).get('/api/availability').set('Cookie', lea);
    expect(none.body).toMatchObject({ week: [], stepMinutes: 30 });
    ws.stub.on('PUT', PATH, { status: 422, type: 'application/problem+json',
      body: JSON.stringify({ status: 422, detail: 'The availability needs opening hours ending after they start.' }) });
    const refused = await put('/api/availability', lea).send(AVAILABILITY);
    expect(refused.status).toBe(422);
    expect(refused.body.detail).toContain('ending after they start');
  });

  it('is none here for a coach of another business', async () => {
    const marco = ws.as(MARCO, LUCIA_COACH);
    expect((await request(ws.app).get('/api/availability').set('Cookie', marco)).status).toBe(404);
    expect((await put('/api/availability', marco).send(AVAILABILITY)).status).toBe(404);
    expect(ws.stub.requests.filter((r) => r.method === 'PUT')).toHaveLength(0);
  });
});
