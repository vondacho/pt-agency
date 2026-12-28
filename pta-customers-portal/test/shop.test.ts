import { randomUUID } from 'node:crypto';
import request from 'supertest';
import { afterAll, beforeAll, beforeEach, describe, expect, it } from 'vitest';
import { plusDays, today } from '@pta/portal-kit';
import { ALICE, articles, site, type Site } from './setup.ts';

const MONTHLY = randomUUID();
const CARD = randomUUID();
const SUMMER = randomUUID();
const tags = (...names: string[]) => names.map((name) => ({ name }));
function article(id: string, name: string, price: number, profile: string[], grants: string[], quota?: { min: number; max: number }) {
  return { id: { id }, name: { content: name }, description: { content: `${name} description` }, validity: { from: '2025-01-01' },
    price: { value: price }, profile: tags(...profile), grants: tags(...grants), quota: quota ?? null };
}
const monthly = article(MONTHLY, 'Monthly group pass', 139, ['SUBSCRIPTION', 'ONE_MONTH'], ['SESSION', 'COURSE']);
const card = article(CARD, '10-session group card', 220, ['PASS', 'ONE_YEAR'], ['SESSION', 'COURSE'], { min: 0, max: 10 });
const summer = article(SUMMER, 'Summer pass', 249, ['SUBSCRIPTION', 'THREE_MONTHS'], ['SESSION', 'COURSE']);
const trial = article(randomUUID(), 'Trial class', 10, ['PASS', 'TRIAL', 'ONE_MONTH'], ['SESSION', 'COURSE'], { min: 0, max: 1 });
const sessions = [
  article(randomUUID(), 'Bootcamp', 20, ['SESSION', 'COURSE'], []),
  article(randomUUID(), 'Small group hiit', 25, ['SESSION', 'COURSE'], []),
  article(randomUUID(), 'Personal training', 90, ['SESSION', 'PERSONAL_TRAINING'], []),
];
const SPA = { 'X-PTA-Request': '1' };

describe("the catalogue and the participant's space", () => {
  let s: Site;
  beforeAll(async () => { s = await site(); });
  afterAll(() => s.stub.close());
  let onSale: unknown[];
  beforeEach(() => {
    s.stub.reset();
    onSale = [card, monthly];
    s.stub.on('GET', '/articles', articles((t, sale) => {
      if (t === 'SUBSCRIPTION,PASS,PROGRAM,EXERCISES,DIGITAL,PRODUCT' && sale === 'true') return onSale;
      if (t === 'SUBSCRIPTION,PASS,SESSION' && sale === 'false') return [card, monthly, summer];
      if (t === 'SESSION') return sessions;
      return undefined;
    }));
  });

  it('lists subscriptions then passes with what they open', async () => {
    const c = await request(s.app).get('/api/catalogue');
    expect(c.status).toBe(200);
    expect(c.body.map((i: any) => i.name)).toEqual(['Monthly group pass', '10-session group card']);
    expect(c.body[0]).toMatchObject({ kind: 'SUBSCRIPTION', duration: '1 month', opens: ['Bootcamp', 'Small group hiit'] });
    expect(c.body[1]).toMatchObject({ kind: 'PASS', duration: '1 year', sessions: 10 });
  });

  it('gives the names and descriptions in their other languages', async () => {
    onSale = [{ ...monthly, translations: { fr: { name: 'Abonnement mensuel', description: 'Tous les cours' } } }, card];
    const bootcamp = sessions[0] as any;
    bootcamp.translations = { fr: { name: 'Plein air' } };
    try {
      const c = await request(s.app).get('/api/catalogue');
      expect(c.body[0]).toMatchObject({ name: 'Monthly group pass', names: { fr: 'Abonnement mensuel' }, descriptions: { fr: 'Tous les cours' },
        opens: ['Bootcamp', 'Small group hiit'], openNames: { Bootcamp: { fr: 'Plein air' } } });
      expect(c.body[1].names).toBeUndefined();
    } finally {
      delete bootcamp.translations;
    }
  });

  it('sells a programme after the rest, online only', async () => {
    const program = article(randomUUID(), 'Programme Dance fit', 39, ['PROGRAM'], []);
    onSale = [program, monthly];
    const c = await request(s.app).get('/api/catalogue');
    expect(c.body.map((i: any) => i.name)).toEqual(['Monthly group pass', 'Programme Dance fit']);
    expect(c.body[1]).toMatchObject({ kind: 'PROGRAM', opens: [] });
    expect(c.body[1].duration).toBeUndefined();
    const asked = await request(s.app).post('/api/me/subscription-requests').set('Cookie', s.alice).set(SPA)
      .send({ articleId: program.id.id });
    expect([asked.status, asked.body.detail]).toEqual([422, 'A programme is bought online.']);
    expect(s.stub.received('POST', `/customers/${ALICE}/subscription-requests`)).toHaveLength(0);
  });

  it('leaves out what is sold to other businesses only', async () => {
    const forBusinesses = { ...article(randomUUID(), 'Steel bottle', 24, ['PRODUCT'], []), market: { clients: false, businessPrice: 16 } };
    const both = { ...article(randomUUID(), 'T-shirt', 35, ['PRODUCT'], []), market: { clients: true, businessPrice: 20 } };
    onSale = [forBusinesses, both];
    const c = await request(s.app).get('/api/catalogue');
    expect(c.body.map((i: any) => i.name)).toEqual(['T-shirt']);
    expect(JSON.stringify(c.body)).not.toContain('businessPrice');
  });

  it('sells products last, online only, sold out or not', async () => {
    const bottle = article(randomUUID(), 'Steel bottle', 24, ['PRODUCT', 'DRINK'], []);
    const shirt = { ...article(randomUUID(), 'T-shirt', 35, ['PRODUCT'], []), soldOut: true };
    onSale = [shirt, bottle, monthly];
    const c = await request(s.app).get('/api/catalogue');
    expect(c.body.map((i: any) => [i.name, i.kind, i.soldOut])).toEqual([
      ['Monthly group pass', 'SUBSCRIPTION', undefined], ['Steel bottle', 'PRODUCT', false], ['T-shirt', 'PRODUCT', true]]);
    const asked = await request(s.app).post('/api/me/subscription-requests').set('Cookie', s.alice).set(SPA)
      .send({ articleId: bottle.id.id });
    expect([asked.status, asked.body.detail]).toEqual([422, 'A product is bought online.']);
  });

  it('sells what is opened online, telling what it holds but never where', async () => {
    const warmUp = { ...article(randomUUID(), 'Warm-up', 12, ['DIGITAL'], []),
      contents: [{ id: randomUUID(), title: 'The video', url: 'https://vimeo.com/76979871' }] };
    const empty = article(randomUUID(), 'Soon', 5, ['DIGITAL'], []);
    const pack = { ...article(randomUUID(), 'Latin cardio', 15, ['EXERCISES'], []), pack: randomUUID() };
    onSale = [warmUp, empty, pack, monthly];
    const c = await request(s.app).get('/api/catalogue');
    expect(c.body.map((i: any) => [i.name, i.kind, i.holds])).toEqual([['Monthly group pass', 'SUBSCRIPTION', undefined],
      ['Latin cardio', 'EXERCISES', undefined], ['Warm-up', 'DIGITAL', ['The video']]]);
    expect(JSON.stringify(c.body)).not.toContain('vimeo');
    const asked = await request(s.app).post('/api/me/subscription-requests').set('Cookie', s.alice).set(SPA).send({ articleId: warmUp.id.id });
    expect([asked.status, asked.body.detail]).toEqual([422, 'A product is bought online.']);
  });

  it('puts the trial first, marked as such', async () => {
    onSale = [card, monthly, trial];
    const c = await request(s.app).get('/api/catalogue');
    expect(c.body.map((i: any) => i.name)).toEqual(['Trial class', 'Monthly group pass', '10-session group card']);
    expect(c.body.map((i: any) => i.trial)).toEqual([true, false, false]);
    expect(c.body[0].sessions).toBe(1);
  });

  it('says a trial refused is for newcomers', async () => {
    onSale = [trial];
    s.stub.on('POST', `/customers/${ALICE}/subscription-requests`, { status: 409 });
    const asked = await request(s.app).post('/api/me/subscription-requests').set('Cookie', s.alice).set(SPA).send({ articleId: trial.id.id });
    expect([asked.status, asked.body.detail])
      .toEqual([409, 'The trial is for newcomers: you have already been a customer, or asked for it.']);
  });

  it('answers 502 when the catalogue is unavailable', async () => {
    s.stub.on('GET', '/articles', { status: 503 });
    const c = await request(s.app).get('/api/catalogue');
    expect([c.status, c.body.detail]).toEqual([502, 'The catalogue is temporarily unavailable.']);
  });

  it('does not call one about to end that another follows', async () => {
    const day = today();
    const sub = (from: string, to: string, more = {}) => ({ id: { id: randomUUID() }, articleId: { id: MONTHLY }, validity: { from, to }, ...more });
    const soon = async (...held: object[]) => {
      s.stub.on('GET', `/customers/${ALICE}/subscriptions`, { json: held });
      s.stub.on('GET', `/customers/${ALICE}/subscription-requests`, { json: [] });
      return (await request(s.app).get('/api/me/subscriptions').set('Cookie', s.alice)).body.subscriptions[0].expiresSoon;
    };
    const held = sub(plusDays(day, -10), plusDays(day, 5));
    expect(await soon(held, sub(plusDays(day, 6), plusDays(day, 60), { reward: true }))).toBe(false);
    expect(await soon(held, sub(plusDays(day, 20), plusDays(day, 60)))).toBe(true);
    expect(await soon(held)).toBe(true);
  });

  it('tells a pass used up from an unlimited subscription', async () => {
    const day = today();
    const held = (article: string, more: object) => ({ id: { id: randomUUID() }, articleId: { id: article }, validity: { from: plusDays(day, -10), to: plusDays(day, 60) }, credits: 0, ...more });
    s.stub.on('GET', `/customers/${ALICE}/subscriptions`, { json: [held(CARD, { quota: { min: 0, max: 10 } }), held(MONTHLY, {})] });
    s.stub.on('GET', `/customers/${ALICE}/subscription-requests`, { json: [] });
    const [card, monthly] = (await request(s.app).get('/api/me/subscriptions').set('Cookie', s.alice)).body.subscriptions;
    expect(card.sessions).toBe(0);
    expect(monthly.sessions).toBeUndefined();
  });

  it('lists current and coming subscriptions with their names, and pending requests', async () => {
    const day = today();
    const sub = (article: string, from: string, to: string, credits = 0) => ({ id: { id: randomUUID() }, articleId: { id: article }, validity: { from, to }, credits });
    s.stub.on('GET', `/customers/${ALICE}/subscriptions`, { json: [
      sub(SUMMER, plusDays(day, -120), plusDays(day, -30)),
      sub(MONTHLY, plusDays(day, -10), plusDays(day, 20)),
      sub(CARD, plusDays(day, 5), plusDays(day, 365), 10),
    ] });
    s.stub.on('GET', `/customers/${ALICE}/subscription-requests`, { json: [
      { id: randomUUID(), articleId: MONTHLY, requestedAt: new Date().toISOString(), status: 'PENDING' },
      { id: randomUUID(), articleId: CARD, requestedAt: new Date().toISOString(), status: 'CONFIRMED', subscriptionId: randomUUID() },
    ] });
    const mine = await request(s.app).get('/api/me/subscriptions').set('Cookie', s.alice);
    expect(mine.status).toBe(200);
    expect(mine.body.subscriptions.map((x: any) => x.name)).toEqual(['Monthly group pass', '10-session group card']);
    expect(mine.body.subscriptions[0]).toMatchObject({ expiresSoon: true });
    expect(mine.body.subscriptions[0].sessions).toBeUndefined();
    expect(mine.body.subscriptions[1]).toMatchObject({ upcoming: true, sessions: 10 });
    expect(mine.body.requests.map((x: any) => x.name)).toEqual(['Monthly group pass']);
  });

  it('lists an unused free pass, neither expiring nor renewed; a used one no more', async () => {
    const day = today();
    const pass = (credits: number) => ({ id: { id: randomUUID() }, articleId: { id: MONTHLY }, validity: { from: day, to: plusDays(day, 30) }, quota: { min: 0, max: 1 }, credits, offered: true });
    s.stub.on('GET', `/customers/${ALICE}/subscriptions`, { json: [pass(1), pass(0)] });
    s.stub.on('GET', `/customers/${ALICE}/subscription-requests`, { json: [] });
    const mine = await request(s.app).get('/api/me/subscriptions').set('Cookie', s.alice);
    expect(mine.body.subscriptions).toHaveLength(1);
    expect(mine.body.subscriptions[0]).toMatchObject({ offered: true, reserved: false, expiresSoon: false, sessions: 1 });
    s.stub.on('GET', `/participants/${ALICE}/reserved-subscriptions`, { json: [mine.body.subscriptions[0].id] });
    expect((await request(s.app).get('/api/me/subscriptions').set('Cookie', s.alice)).body.subscriptions[0].reserved).toBe(true);
  });

  it('requests a subscription of the catalogue', async () => {
    s.stub.on('POST', `/customers/${ALICE}/subscription-requests`, { status: 201, json: {
      id: randomUUID(), articleId: MONTHLY, requestedAt: new Date().toISOString(), status: 'PENDING' } });
    const asked = await request(s.app).post('/api/me/subscription-requests').set('Cookie', s.alice).set(SPA).send({ articleId: MONTHLY });
    expect(asked.status).toBe(201);
    expect(asked.body).toMatchObject({ name: 'Monthly group pass', status: 'PENDING' });
    expect(s.stub.received('POST', `/customers/${ALICE}/subscription-requests`)[0].body).toEqual({ articleId: MONTHLY });
  });

  it('refuses articles outside the catalogue', async () => {
    const asked = await request(s.app).post('/api/me/subscription-requests').set('Cookie', s.alice).set(SPA).send({ articleId: SUMMER });
    expect([asked.status, asked.body.detail]).toEqual([422, 'This subscription cannot be requested.']);
    expect(s.stub.received('POST', `/customers/${ALICE}/subscription-requests`)).toHaveLength(0);
  });

  it('explains a second request', async () => {
    s.stub.on('POST', `/customers/${ALICE}/subscription-requests`, { status: 409 });
    const asked = await request(s.app).post('/api/me/subscription-requests').set('Cookie', s.alice).set(SPA).send({ articleId: MONTHLY });
    expect([asked.status, asked.body.detail]).toEqual([409, 'You have already requested this subscription.']);
  });

  it('can no longer cancel a handled request', async () => {
    const id = randomUUID();
    s.stub.on('DELETE', `/customers/${ALICE}/subscription-requests/${id}`, { status: 422 });
    const cancelled = await request(s.app).delete(`/api/me/subscription-requests/${id}`).set('Cookie', s.alice).set(SPA);
    expect([cancelled.status, cancelled.body.detail]).toEqual([422, 'This request has already been handled by the agency.']);
  });

  it('needs the SPA header for requests', async () => {
    const asked = await request(s.app).post('/api/me/subscription-requests').set('Cookie', s.alice).send({ articleId: MONTHLY });
    expect(asked.status).toBe(403);
    expect(s.stub.received('POST', `/customers/${ALICE}/subscription-requests`)).toHaveLength(0);
  });

  it("lists the participant's coming bookings", async () => {
    s.stub.on('GET', `/participants/${ALICE}/bookings`, (r) => ({ json: r.query.get('from') === today()
      ? [{ id: randomUUID(), title: 'Bootcamp', participantBooking: 'DONE' }] : [] }));
    const mine = await request(s.app).get('/api/me/bookings').set('Cookie', s.alice);
    expect(mine.body.map((b: any) => [b.title, b.participantBooking])).toEqual([['Bootcamp', 'DONE']]);
  });

  it('needs a signed-in participant', async () => {
    for (const path of ['/api/me/subscriptions', '/api/me/bookings', '/api/me/profile']) {
      expect((await request(s.app).get(path)).status).toBe(401);
    }
  });

  it('is no space for an account not linked', async () => {
    expect((await request(s.app).get('/api/me/subscriptions').set('Cookie', s.as('carol'))).status).toBe(403);
  });

  it("reads the profile from the customer", async () => {
    s.stub.on('GET', `/customers/${ALICE}`, { json: { firstName: { content: 'Alice' }, lastName: { content: 'Martin' },
      email: { address: 'alice@example.ch' }, phone: { number: '+41791234567' },
      delivery: { streetNo: 'Rue du Lac 12', zip: '1003', city: 'Lausanne', region: 'VD', country: 'CH' } } });
    const profile = await request(s.app).get('/api/me/profile').set('Cookie', s.alice);
    expect(profile.body).toMatchObject({ firstName: 'Alice', email: 'alice@example.ch', delivery: { city: 'Lausanne' } });
  });

  it('updates the contact details', async () => {
    s.stub.on('PATCH', `/customers/${ALICE}/connection`, { status: 204 });
    const saved = await request(s.app).put('/api/me/profile/contact').set('Cookie', s.alice).set(SPA)
      .send({ email: ' alice@new.ch ', phone: '+41790000000' });
    expect(saved.status).toBe(204);
    const sent = s.stub.received('PATCH', `/customers/${ALICE}/connection`)[0].query;
    expect([sent.get('email'), sent.get('phone')]).toEqual(['alice@new.ch', '+41790000000']);
  });

  it('explains invalid contact details', async () => {
    s.stub.on('PATCH', `/customers/${ALICE}/connection`, { status: 400 });
    const saved = await request(s.app).put('/api/me/profile/contact').set('Cookie', s.alice).set(SPA)
      .send({ email: 'not-an-address', phone: '123' });
    expect([saved.status, saved.body.detail]).toEqual([400, 'Please check the e-mail address and the phone number.']);
  });

  it("updates addresses in the customer's format", async () => {
    s.stub.on('PATCH', `/customers/${ALICE}/location`, { status: 204 });
    const saved = await request(s.app).put('/api/me/profile/address').set('Cookie', s.alice).set(SPA)
      .send({ delivery: { streetNo: 'Av. de Cour 1', zip: '1007', city: 'Lausanne', country: 'CH' } });
    expect(saved.status).toBe(204);
    const sent = s.stub.received('PATCH', `/customers/${ALICE}/location`)[0].query;
    expect([sent.get('delivery'), sent.has('billing')]).toEqual(['Av. de Cour 1,1007,Lausanne,,CH', false]);
  });

  it('refuses incomplete or unsupported addresses', async () => {
    const put = (delivery: object) => request(s.app).put('/api/me/profile/address').set('Cookie', s.alice).set(SPA).send({ delivery });
    const incomplete = await put({ streetNo: 'Av. de Cour 1', city: 'Lausanne', country: 'CH' });
    expect([incomplete.status, incomplete.body.detail]).toEqual([400, 'Please give a postcode, a town and a country.']);
    const comma = await put({ streetNo: 'Av. de Cour 1, 2nd floor', zip: '1007', city: 'Lausanne', country: 'CH' });
    expect([comma.status, comma.body.detail]).toEqual([400, 'Addresses cannot contain commas.']);
    expect(s.stub.received('PATCH', `/customers/${ALICE}/location`)).toHaveLength(0);
  });
});
