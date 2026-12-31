import { randomUUID } from 'node:crypto';
import request from 'supertest';
import { afterAll, beforeAll, beforeEach, describe, expect, it } from 'vitest';
import { plusDays, today } from '@pta/portal-kit';
import { ALICE, articles, site, type Site } from './setup.ts';

const SPA = { 'X-PTA-Request': '1' };
const SESSION = randomUUID();
const COURSE = randomUUID();
const UNLIMITED = randomUUID();
const TEN_SESSIONS = randomUUID();
const SUMMER = randomUUID();
const DAY = plusDays(today(), 3);
const named = (id: string, name: string, course?: object) => ({ id: { id }, name: { content: name }, profile: [], grants: [], course });

describe('sessions and bookings', () => {
  let s: Site;
  beforeAll(async () => { s = await site(); });
  afterAll(() => s.stub.close());
  beforeEach(() => {
    s.stub.reset();
    s.stub.on('GET', `/sessions/${SESSION}/details`, { json: {
      session: { id: SESSION, title: 'Bootcamp', day: DAY, start: '10:00:00', end: '11:00:00', location: 'Parc de Milan' },
      articleId: COURSE,
      instructor: { id: randomUUID(), name: 'Marco Rossi', bio: 'Group coach' },
      venue: { id: randomUUID(), name: 'Parc de Milan', address: 'Avenue de Milan, 1007 Lausanne', accessNotes: 'At the fountain', mapUrl: 'https://map' },
      note: 'Partner challenge', cancellationHours: 12, cancellableUntil: `${plusDays(DAY, -1)}T22:00:00`,
    } });
    s.stub.on('GET', `/articles/${COURSE}`, { json: named(COURSE, 'Bootcamp',
      { objectives: ['Outdoor circuits', 'Team spirit'], level: 'All levels', prerequisites: 'From 14 years', whatToBring: 'Water and a mat' }) });
    s.stub.on('GET', `/articles/${COURSE}/subscriptions`, { json: [{ id: UNLIMITED }, { id: TEN_SESSIONS }, { id: SUMMER }] });
    s.stub.on('GET', '/articles', articles((_tags, sale) => (sale === 'true'
      ? [named(UNLIMITED, 'Unlimited pass'), named(TEN_SESSIONS, '10-session group card')]
      : [named(UNLIMITED, 'Unlimited pass'), named(TEN_SESSIONS, '10-session group card'), named(SUMMER, 'Summer pass')])));
  });

  it('tells the venues and what maps are drawn with, to anyone', async () => {
    const venue = { id: SESSION, name: 'Parc de Milan', address: 'Avenue de Milan, 1007 Lausanne', position: { latitude: 46.5147, longitude: 6.6219 }, country: 'CH' };
    s.stub.on('GET', '/venues', { json: [venue] });
    expect((await request(s.app).get('/api/venues')).body).toEqual([venue]);
    s.stub.on('GET', '/venues', { status: 503 });
    expect((await request(s.app).get('/api/venues')).status).toBe(502);
    expect((await request(s.app).get('/api/map')).body).toHaveProperty('tiles');
  });

  it('relays the sessions, telling a signed-in participant their bookings', async () => {
    s.stub.on('GET', '/sessions', (r) => ({ json: [{ id: SESSION, title: 'Small group HIIT', participantBooking: r.query.get('participant') ? 'DONE' : undefined }] }));
    const mine = await request(s.app).get('/api/sessions?from=2026-11-23&to=2026-11-29').set('Cookie', s.alice);
    expect(mine.body[0].participantBooking).toBe('DONE');
    const sent = s.stub.received('GET', '/sessions')[0].query;
    expect([sent.get('from'), sent.get('to'), sent.get('participant')]).toEqual(['2026-11-23', '2026-11-29', ALICE]);
    expect((await request(s.app).get('/api/sessions')).status).toBe(200);
    expect(s.stub.received('GET', '/sessions')[1].query.has('participant')).toBe(false);
  });

  // pta-booking tells of the personal trainings, and whose they are, only to whoever asks for them all
  it("never asks for the other clients' personal trainings", async () => {
    s.stub.on('GET', '/sessions', (r) => ({ json: r.query.has('appointments') ? [{ id: SESSION, title: 'Personal training', client: ALICE }] : [] }));
    for (const query of ['', '?appointments=true']) {
      expect((await request(s.app).get(`/api/sessions${query}`).set('Cookie', s.alice)).body).toEqual([]);
      await request(s.app).get(`/api/sessions/${SESSION}/overview${query}`).set('Cookie', s.alice);
    }
    expect(s.stub.received('GET', '/sessions').concat(s.stub.received('GET', `/sessions/${SESSION}/details`)).filter((r) => r.query.has('appointments'))).toEqual([]);
  });

  it("have their article's name in its other languages, unless given a title of their own", async () => {
    const zumba = { ...named(COURSE, 'Zumba douce'), translations: { en: { name: 'Gentle Zumba' }, de: { description: 'Sanft' } } };
    s.stub.on('GET', '/articles', articles((tags) => (tags === 'SESSION' ? [zumba] : [])));
    s.stub.on('GET', '/sessions', { json: [{ id: SESSION, title: 'Zumba douce' }, { id: SESSION, title: 'Zumba de Noël' }] });
    const list = await request(s.app).get('/api/sessions');
    expect(list.body.map((x: any) => x.titles)).toEqual([{ en: 'Gentle Zumba' }, undefined]);
    s.stub.on('GET', '/articles', { status: 500 });
    const without = await request(s.app).get('/api/sessions');
    expect([without.status, without.body[0].title]).toEqual([200, 'Zumba douce']);

    s.stub.on('GET', `/articles/${COURSE}`, { json: { ...named(COURSE, 'Bootcamp'), course: { objectives: ['Team spirit'] },
      translations: { fr: { name: 'Entraînement en plein air', objectives: ['Esprit d’équipe'], level: 'Tous niveaux', prerequisites: 'Dès 14 ans', whatToBring: 'De l’eau' }, de: { name: 'Draussen', objectives: [] } } } });
    const overview = await request(s.app).get(`/api/sessions/${SESSION}/overview`);
    expect(overview.body.course).toMatchObject({ objectives: ['Team spirit'],
      translations: { fr: { objectives: ['Esprit d’équipe'], level: 'Tous niveaux', prerequisites: 'Dès 14 ans', whatToBring: 'De l’eau' } } });
    expect(overview.body.course.translations).not.toHaveProperty('de');
    expect(overview.body.session).toMatchObject({ title: 'Bootcamp', titles: { fr: 'Entraînement en plein air', de: 'Draussen' } });
  });

  it('relays an invalid period as 400 and an unavailable booking as 502', async () => {
    s.stub.on('GET', '/sessions', { status: 400 });
    const invalid = await request(s.app).get('/api/sessions');
    expect([invalid.status, invalid.body.status]).toEqual([400, 400]);
    s.stub.on('GET', '/sessions', { status: 500 });
    const down = await request(s.app).get('/api/sessions');
    expect([down.status, down.body.detail]).toEqual([502, 'Sessions are temporarily unavailable.']);
  });

  it('gives anyone the course, the instructor, the venue and the conditions', async () => {
    const o = await request(s.app).get(`/api/sessions/${SESSION}/overview`);
    expect(o.status).toBe(200);
    expect(o.body).toMatchObject({
      session: { title: 'Bootcamp' }, course: { objectives: ['Outdoor circuits', 'Team spirit'], level: 'All levels' },
      instructor: { name: 'Marco Rossi' }, venue: { address: 'Avenue de Milan, 1007 Lausanne' }, note: 'Partner challenge',
      cancellationHours: 12, cancellationOpen: true, incomplete: false,
    });
    expect(o.body.access.map((a: any) => a.name)).toEqual(['10-session group card', 'Unlimited pass']);
    expect(o.body.access[0].onSale).toBe(true);
    expect(o.body.youHoldOne).toBeUndefined();
  });

  it('tells a participant which subscription they hold', async () => {
    s.stub.on('GET', `/customers/${ALICE}/subscriptions`, { json: [
      { id: { id: randomUUID() }, articleId: { id: SUMMER }, validity: { from: plusDays(DAY, -30) } },
      // expired before the session: not held
      { id: { id: randomUUID() }, articleId: { id: UNLIMITED }, validity: { from: plusDays(DAY, -365), to: plusDays(DAY, -1) } },
    ] });
    const o = await request(s.app).get(`/api/sessions/${SESSION}/overview`).set('Cookie', s.alice);
    expect(o.body.access.map((a: any) => a.name)).toEqual(['Summer pass', '10-session group card', 'Unlimited pass']);
    expect(o.body.access[0]).toMatchObject({ held: true, onSale: false });
    expect(o.body.access[2].held).toBe(false);
    expect(o.body.youHoldOne).toBe(true);
    expect(s.stub.received('GET', `/sessions/${SESSION}/details`)[0].query.get('participant')).toBe(ALICE);
  });

  it('tells a participant they hold a free pass for the session, unused', async () => {
    const pass = (credits: number, article = COURSE) => ({ id: { id: randomUUID() }, articleId: { id: article },
      validity: { from: plusDays(DAY, -3), to: plusDays(DAY, 20) }, quota: { min: 0, max: 1 }, credits, offered: true });
    const overview = async (...held: object[]) => {
      s.stub.on('GET', `/customers/${ALICE}/subscriptions`, { json: held });
      return (await request(s.app).get(`/api/sessions/${SESSION}/overview`).set('Cookie', s.alice)).body;
    };
    const free = await overview(pass(1));
    expect(free.access[0]).toMatchObject({ id: COURSE, name: 'Bootcamp', offered: true, held: true, onSale: false });
    expect(free.youHoldOne).toBe(true);
    const other = pass(1);
    s.stub.on('GET', `/participants/${ALICE}/reserved-subscriptions`, { json: [other.id.id] });
    const reserved = await overview(other);
    expect(reserved.access[0]).toMatchObject({ id: COURSE, offered: true, held: false, reserved: true });
    expect(reserved.youHoldOne).toBe(false);
    expect((await overview(pass(0))).youHoldOne).toBe(false);
    expect((await overview(pass(1, randomUUID()))).youHoldOne).toBe(false);
  });

  it('does not count a pass used up as held: another can be bought', async () => {
    const card = (credits: number) => ({ id: { id: randomUUID() }, articleId: { id: UNLIMITED },
      validity: { from: plusDays(DAY, -90), to: plusDays(DAY, 275) }, quota: { min: 0, max: 10 }, credits, offered: false });
    const holds = async (...held: object[]) => {
      s.stub.on('GET', `/customers/${ALICE}/subscriptions`, { json: held });
      return (await request(s.app).get(`/api/sessions/${SESSION}/overview`).set('Cookie', s.alice)).body.youHoldOne;
    };
    expect(await holds(card(1))).toBe(true);
    expect(await holds(card(0))).toBe(false);
    expect(await holds(card(0), card(10))).toBe(true);
  });

  it('says a free pass is reserved by another booking', async () => {
    s.stub.on('POST', `/sessions/${SESSION}/bookings/${ALICE}`, { status: 422, json: { code: 'FreePassReserved', detail: '-' } });
    const refused = await request(s.app).post(`/api/sessions/${SESSION}/booking`).set('Cookie', s.alice).set('X-PTA-Request', '1');
    expect([refused.status, refused.body.code, refused.body.detail])
      .toEqual([422, 'FreePassReserved', 'Your free session is reserved by another booking: cancel that one to use it here.']);
  });

  it('is incomplete but readable without the catalogue', async () => {
    s.stub.on('GET', `/articles/${COURSE}`, { status: 503 });
    s.stub.on('GET', `/articles/${COURSE}/subscriptions`, { status: 503 });
    const o = await request(s.app).get(`/api/sessions/${SESSION}/overview`);
    expect(o.status).toBe(200);
    expect(o.body).toMatchObject({ venue: { name: 'Parc de Milan' }, access: [], incomplete: true });
    expect(o.body.course).toBeUndefined();
  });

  it('is 404 for an unknown session and 502 for an unavailable booking', async () => {
    const unknown = randomUUID();
    expect((await request(s.app).get(`/api/sessions/${unknown}/overview`)).status).toBe(404);
    s.stub.on('GET', `/sessions/${unknown}/details`, { status: 503 });
    expect((await request(s.app).get(`/api/sessions/${unknown}/overview`)).status).toBe(502);
    expect((await request(s.app).get('/api/sessions/not-a-uuid/overview')).status).toBe(404);
  });

  it('books and cancels for the signed-in participant', async () => {
    s.stub.on('POST', `/sessions/${SESSION}/bookings/${ALICE}`, { status: 201, json: { session: { id: SESSION }, status: 'DONE' } });
    const booked = await request(s.app).post(`/api/sessions/${SESSION}/booking`).set('Cookie', s.alice).set(SPA);
    expect([booked.status, booked.body]).toEqual([201, { session: SESSION, status: 'DONE' }]);
    s.stub.on('DELETE', `/sessions/${SESSION}/bookings/${ALICE}`, { status: 204 });
    expect((await request(s.app).delete(`/api/sessions/${SESSION}/booking`).set('Cookie', s.alice).set(SPA)).status).toBe(204);
  });

  it('refuses anonymous visitors, missing headers and accounts not linked', async () => {
    expect((await request(s.app).post(`/api/sessions/${SESSION}/booking`).set(SPA)).status).toBe(401);
    expect((await request(s.app).post(`/api/sessions/${SESSION}/booking`).set('Cookie', s.alice)).status).toBe(403);
    const carol = await request(s.app).post(`/api/sessions/${SESSION}/booking`).set('Cookie', s.as('carol')).set(SPA);
    expect([carol.status, carol.body.detail]).toEqual([403, 'Your account is not linked to a participant yet. Please contact the agency.']);
    expect(s.stub.received('POST', `/sessions/${SESSION}/bookings/${ALICE}`)).toHaveLength(0);
  });

  it("explains pta-booking's refusals", async () => {
    const book = () => request(s.app).post(`/api/sessions/${SESSION}/booking`).set('Cookie', s.alice).set(SPA);
    s.stub.on('POST', `/sessions/${SESSION}/bookings/${ALICE}`, { status: 422 });
    expect((await book()).body).toMatchObject({ code: 'NoActiveSubscription', detail: 'You have no active subscription valid for this session.' });
    s.stub.on('POST', `/sessions/${SESSION}/bookings/${ALICE}`, { status: 409 });
    expect((await book()).body.detail).toBe('This session has just changed. Please try again.');
  });

  it('tells the deadline of a refused cancellation', async () => {
    s.stub.on('DELETE', `/sessions/${SESSION}/bookings/${ALICE}`, { status: 422 });
    const refused = await request(s.app).delete(`/api/sessions/${SESSION}/booking`).set('Cookie', s.alice).set(SPA);
    expect(refused.body).toMatchObject({ status: 422, code: 'CancellationClosed', values: { hours: 12 }, detail: 'Cancellations close 12 hours before the session.' });
  });
});

describe('appointments', () => {
  const PERSONAL = randomUUID();
  const MONDAY_9 = `${plusDays(today(), 10)}T09:00`;
  let s: Site;
  beforeAll(async () => { s = await site(); });
  afterAll(() => s.stub.close());
  beforeEach(() => s.stub.reset());
  const service = (id: string, name: string, appointment: object | null, profile = ['SESSION']) =>
    ({ id: { id }, name: { content: name }, price: { value: 90 }, profile: profile.map((n) => ({ name: n })), grants: [], appointment });

  it('lists the articles booked as appointments', async () => {
    s.stub.on('GET', '/articles', { json: [
      service(PERSONAL, 'Personal training', { durationMinutes: 60, formats: [{ format: 'HOME', price: 110 }, { format: 'REMOTE', price: 70 }], maxPeople: 1 }),
      service(randomUUID(), 'Bootcamp', null),
    ] });
    const list = await request(s.app).get('/api/appointments/services');
    expect(list.body.map((x: any) => x.name)).toEqual(['Personal training']);
    expect(list.body[0].durationMinutes).toBe(60);
    expect(list.body[0].formats.map((f: any) => f.format)).toEqual(['HOME', 'REMOTE']);
  });

  it('gives each service the trial that opens it', async () => {
    const tag = (...n: string[]) => n.map((name) => ({ name }));
    s.stub.on('GET', '/articles', articles((tags) => (tags === 'SESSION'
      ? [service(PERSONAL, 'Personal training', { durationMinutes: 60, formats: [{ format: 'GYM', price: 90 }], maxPeople: 1 }, ['SESSION', 'PERSONAL_TRAINING'])]
      : [
        { id: { id: randomUUID() }, name: { content: 'Trial week' }, price: { value: 29 }, profile: tag('SUBSCRIPTION', 'TRIAL'), grants: tag('SESSION', 'COURSE') },
        { id: { id: randomUUID() }, name: { content: 'Personal training trial' }, price: { value: 20 }, profile: tag('PASS', 'TRIAL'),
          grants: tag('SESSION', 'PERSONAL_TRAINING') },
      ])));
    const list = await request(s.app).get('/api/appointments/services');
    expect(list.body[0].trial).toMatchObject({ name: 'Personal training trial', price: 20 });
  });

  it('books for the participant themselves', async () => {
    s.stub.on('POST', '/appointments', { status: 201, json: { id: randomUUID(), title: 'Personal training', meetingUrl: 'https://meet.jit.si/pta-abc' } });
    const booked = await request(s.app).post('/api/me/appointments').set('Cookie', s.alice).set(SPA)
      .send({ service: PERSONAL, format: 'REMOTE', start: MONDAY_9 });
    expect([booked.status, booked.body.meetingUrl]).toEqual([201, 'https://meet.jit.si/pta-abc']);
    expect(s.stub.received('POST', '/appointments')[0].body).toMatchObject({ participant: ALICE, article: PERSONAL, people: 1 });
  });

  it('relays a refusal with its code', async () => {
    s.stub.on('POST', '/appointments', { status: 409, json: { code: 'SlotNotFree', detail: 'taken' } });
    const refused = await request(s.app).post('/api/me/appointments').set('Cookie', s.alice).set(SPA)
      .send({ service: PERSONAL, format: 'HOME', start: MONDAY_9, address: 'Rua A 1', postcode: '1000-001' });
    expect(refused.status).toBe(409);
    expect(refused.body).toMatchObject({ code: 'SlotNotFree', detail: 'This slot was just taken: please choose another one.' });
  });

  it('needs a linked participant', async () => {
    expect((await request(s.app).post('/api/me/appointments').send({ service: PERSONAL, format: 'REMOTE', start: MONDAY_9 })).status).toBe(401);
    expect(s.stub.requests).toHaveLength(0);
  });

  it("holds the slot, then opens the payment in the participant's language", async () => {
    const session = randomUUID();
    s.stub.on('POST', '/appointments/holds', { status: 201, json: { id: session, day: MONDAY_9.substring(0, 10) } });
    s.stub.on('POST', '/checkouts/appointments', { status: 201, json: { id: randomUUID(), checkoutUrl: 'https://checkout.stripe.test/c/pay/cs_1' } });
    const paid = await request(s.app).post('/api/me/appointments/checkout?language=pt').set('Cookie', s.alice).set(SPA)
      .send({ service: PERSONAL, format: 'REMOTE', start: MONDAY_9 });
    expect([paid.status, paid.body.checkoutUrl]).toEqual([201, 'https://checkout.stripe.test/c/pay/cs_1']);
    expect(s.stub.received('POST', '/checkouts/appointments')[0].body).toMatchObject({ session, customer: ALICE, format: 'REMOTE',
      language: 'pt', successUrl: 'http://localhost:8081/shop/payment?order={order}',
      cancelUrl: `http://localhost:8081/book?payment=cancelled&held=${session}` });
  });

  it('releases the hold when the payment cannot be opened', async () => {
    const session = randomUUID();
    s.stub.on('POST', '/appointments/holds', { status: 201, json: { id: session, day: MONDAY_9.substring(0, 10) } });
    s.stub.on('POST', '/checkouts/appointments', { status: 503 });
    s.stub.on('DELETE', `/appointments/${session}/hold`, { status: 204 });
    const paid = await request(s.app).post('/api/me/appointments/checkout').set('Cookie', s.alice).set(SPA)
      .send({ service: PERSONAL, format: 'REMOTE', start: MONDAY_9 });
    expect(paid.status).toBe(502);
    expect(s.stub.received('DELETE', `/appointments/${session}/hold`)[0].query.get('participant')).toBe(ALICE);
  });

  it('frees the slot of who comes back without paying, theirs only', async () => {
    const session = randomUUID();
    const free = () => request(s.app).delete(`/api/me/appointments/holds/${session}`);
    s.stub.on('DELETE', `/appointments/${session}/hold`, { status: 204 });
    expect((await free().set(SPA)).status).toBe(401);
    expect((await free().set('Cookie', s.alice)).status).toBe(403);
    expect(s.stub.received('DELETE', `/appointments/${session}/hold`)).toHaveLength(0);
    expect((await free().set('Cookie', s.alice).set(SPA)).status).toBe(204);
    expect(s.stub.received('DELETE', `/appointments/${session}/hold`)[0].query.get('participant')).toBe(ALICE);
    // its time is over: it is free
    s.stub.on('DELETE', `/appointments/${session}/hold`, { status: 404 });
    expect((await free().set('Cookie', s.alice).set(SPA)).status).toBe(204);
    s.stub.on('DELETE', `/appointments/${session}/hold`, { status: 503 });
    expect((await free().set('Cookie', s.alice).set(SPA)).status).toBe(502);
  });
});
