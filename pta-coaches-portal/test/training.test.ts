import request from 'supertest';
import { afterAll, beforeAll, beforeEach, describe, expect, it } from 'vitest';
import { LEA, workspace, type Workspace } from './setup.ts';

const SALSA = '70000000-0000-0000-0000-000000000011';
const CAMILLE = '21000000-0000-0000-0000-000000000001';
let ws: Workspace;
let lea: string;
let dana: string;
beforeAll(async () => {
  ws = await workspace();
  lea = ws.as(LEA, { 'lucia-nunez': ['coach'] });
  dana = ws.as('dana', { 'lucia-nunez': ['staff'] });
});
afterAll(() => ws.stub.close());
beforeEach(() => ws.stub.reset());
const get = (path: string, cookie = lea) => request(ws.app).get(path).set('Cookie', cookie);
const post = (path: string) => request(ws.app).post(path).set('Cookie', lea).set('X-PTA-Request', '1');

/** The business's exercise library, from pta-training. */
describe('the library', () => {
  it("searches the business's library", async () => {
    ws.stub.on('GET', '/exercises', { json: [{ id: SALSA, name: { en: 'Salsa basic step' }, level: 'BEGINNER' }] },
      { level: 'BEGINNER', equipment: 'NONE' });
    const res = await get('/api/library/exercises?level=BEGINNER&equipment=NONE&q=');
    expect(res.status).toBe(200);
    expect(res.body.map((e: any) => e.name.en)).toEqual(['Salsa basic step']);
    const asked = ws.stub.received('GET', '/exercises')[0];
    expect(asked.headers['x-pta-tenant']).toBe('lucia-nunez');
    expect(asked.query.has('q')).toBe(false);
  });

  it('writes an exercise as its author', async () => {
    ws.stub.on('POST', '/exercises', { status: 201, json: { id: SALSA, name: { en: 'Merengue' }, author: LEA } });
    const res = await post('/api/library/exercises').send({ name: { en: 'Merengue' }, author: 'someone-else' });
    expect(res.status).toBe(201);
    expect(res.body.author).toBe(LEA);
    expect(ws.stub.received('POST', '/exercises')[0].body.author).toBe(LEA);
  });

  it('relays why an exercise is refused', async () => {
    ws.stub.on('POST', '/exercises', { status: 400, type: 'application/problem+json', body: JSON.stringify({
      title: 'Bad Request', status: 400, detail: 'The video is a YouTube or Vimeo link (https).' }) });
    const res = await post('/api/library/exercises').send({ name: { en: 'X' }, videoUrl: 'x' });
    expect(res.status).toBe(400);
    expect(res.body.detail).toBe('The video is a YouTube or Vimeo link (https).');
  });

  it('serves and uploads pictures', async () => {
    const png = Buffer.from([0x89, 0x50, 0x4e, 0x47, 13, 10, 26, 10]);
    ws.stub.on('GET', `/exercises/${SALSA}/pictures/a.png`, { body: png, type: 'image/png' });
    const picture = await get(`/api/library/exercises/${SALSA}/pictures/a.png`);
    expect([picture.status, picture.type]).toEqual([200, 'image/png']);
    ws.stub.on('POST', `/exercises/${SALSA}/pictures`, { status: 201, json: { name: 'b.png', contentType: 'image/png', size: 8 } });
    const uploaded = await post(`/api/library/exercises/${SALSA}/pictures`).set('Content-Type', 'image/png').send(png);
    expect(uploaded.status).toBe(201);
    expect(uploaded.body.name).toBe('b.png');
    const sent = ws.stub.received('POST', `/exercises/${SALSA}/pictures`)[0];
    expect(sent.headers['content-type']).toContain('image/png');
    expect(sent.raw).toEqual(png);
  });

  it('is for coaches', async () => {
    expect((await get('/api/library/exercises', dana)).status).toBe(403);
  });
});

/** The marketplace of pta-training, for Lucia Núñez's coaches. */
describe('the marketplace', () => {
  const PUSH_UP = '70000000-0000-0000-0000-000000000003';
  beforeEach(() => ws.stub.on('GET', '/tenants/fabien-gerard', { json: { id: 'fabien-gerard', name: 'Fabien Gérard' } }));

  it('offers exercises with the name of the business sharing them', async () => {
    ws.stub.on('GET', '/marketplace', { json: [{ id: PUSH_UP, name: { en: 'Push-up' }, owner: 'fabien-gerard', used: false }] });
    const res = await get('/api/marketplace');
    expect(res.body.map((e: any) => e.name.en)).toEqual(['Push-up']);
    expect(res.body.map((e: any) => e.ownerName)).toEqual(['Fabien Gérard']);
  });

  it('copies as the coach, and the library names whose it is', async () => {
    ws.stub.on('POST', `/marketplace/${PUSH_UP}/copy`, { status: 201, json: { id: 'c1', copiedFrom: 'fabien-gerard' } });
    const copy = await post(`/api/marketplace/${PUSH_UP}/copy`);
    expect(copy.status).toBe(201);
    expect(copy.body.copiedFromName).toBe('Fabien Gérard');
    expect(ws.stub.received('POST', `/marketplace/${PUSH_UP}/copy`)[0].body.author).toBe(LEA);
    ws.stub.on('GET', '/exercises', { json: [{ id: PUSH_UP, name: { en: 'Push-up' }, owner: 'fabien-gerard' }, { id: 'e2', name: { en: 'Salsa' } }] });
    expect((await get('/api/library/exercises')).body.map((e: any) => e.ownerName)).toEqual(['Fabien Gérard', undefined]);
  });

  it('says when an exercise is no longer shared', async () => {
    for (const how of ['use', 'copy']) {
      ws.stub.on('POST', `/marketplace/${PUSH_UP}/${how}`, { status: 404, json: { detail: `No shared exercise ${PUSH_UP}` } });
      const { status, body } = await post(`/api/marketplace/${PUSH_UP}/${how}`);
      expect([status, body.code, body.detail]).toEqual([404, 'ExerciseNotShared', 'This exercise is no longer shared.']);
    }
  });

  it('is for coaches', async () => {
    expect((await get('/api/marketplace', dana)).status).toBe(403);
  });
});

/** The business's programmes, from pta-training. */
describe('the programmes', () => {
  const DANCE_FIT = '72000000-0000-0000-0000-000000000011';

  it('are listed with their client name', async () => {
    ws.stub.on('GET', '/programs', { json: [{ id: 'p1', customer: CAMILLE, title: 'Dance without pain' }, { id: DANCE_FIT, title: 'Dance fit, 4 weeks' }] });
    ws.stub.on('GET', `/customers/${CAMILLE}`, { json: { firstName: { content: 'Camille' }, lastName: { content: 'Roux' } } });
    const res = await get('/api/programs');
    expect(res.body.map((p: any) => p.title)).toEqual(['Dance without pain', 'Dance fit, 4 weeks']);
    expect(res.body.map((p: any) => p.customerName)).toEqual(['Camille Roux', undefined]);
    expect(ws.stub.received('GET', '/programs')[0].headers['x-pta-tenant']).toBe('lucia-nunez');
  });

  it('are listed without the name of who closed their account', async () => {
    ws.stub.on('GET', '/programs', { json: [{ id: 'p1', customer: CAMILLE, title: 'Dance without pain' }] });
    ws.stub.on('GET', `/customers/${CAMILLE}`, { json: { firstName: { content: 'Camille' }, lastName: { content: 'Roux' }, closing: { by: 'OWNER' } } });
    expect((await get('/api/programs')).body).toEqual([{ id: 'p1', customer: CAMILLE, title: 'Dance without pain', former: true }]);
  });

  it('are created and copied as the coach', async () => {
    ws.stub.on('POST', '/programs', { status: 201, json: { id: 'p2' } });
    expect((await post('/api/programs').send({ title: 'X', author: 'other' })).status).toBe(201);
    expect(ws.stub.received('POST', '/programs')[0].body.author).toBe(LEA);
    ws.stub.on('POST', `/programs/${DANCE_FIT}/copy`, { status: 201, json: { id: 'p3' } });
    expect((await post(`/api/programs/${DANCE_FIT}/copy`).send({ customer: CAMILLE, author: 'other' })).status).toBe(201);
    expect(ws.stub.received('POST', `/programs/${DANCE_FIT}/copy`)[0].body).toEqual({ customer: CAMILLE, author: LEA });
  });

  it('are for coaches', async () => {
    expect((await get('/api/programs', dana)).status).toBe(403);
  });
});

/** Clients' training profiles for the coaches of their business. */
describe('the training profiles', () => {
  const ANAMNESIS = { customer: CAMILLE, version: 1, level: 'BEGINNER', conditions: ['KNEE'], screening: { BONE_OR_JOINT: true },
    submittedAt: '2026-12-01T18:00:00Z', doctorFirst: true, reviewed: false };
  const READ = { version: 1, submittedAt: '2026-12-01T18:00:00Z' };
  beforeEach(() => {
    ws.stub.on('GET', `/customers/${CAMILLE}`, (r) => (r.headers['x-pta-tenant'] === 'lucia-nunez'
      ? { json: { firstName: { content: 'Camille' }, lastName: { content: 'Roux' }, email: { address: 'camille@example.com' } } } : { status: 404 }));
    ws.stub.on('GET', '/platform/instructors', { json: [{ business: 'lucia-nunez', id: '61000000-0000-0000-0000-000000000002', name: 'Léa' }] },
      { account: LEA });
  });

  it('to review are listed with their names', async () => {
    ws.stub.on('GET', '/anamneses/to-review', { json: [ANAMNESIS] });
    const res = await get('/api/profiles/to-review');
    expect(res.status).toBe(200);
    expect(res.body.map((p: any) => p.name)).toEqual(['Camille Roux']);
    expect(res.body.map((p: any) => p.doctorFirst)).toEqual([true]);
  });

  it("show a client's with its history and the library for them", async () => {
    ws.stub.on('GET', `/customers/${CAMILLE}/anamnesis`, { json: ANAMNESIS });
    ws.stub.on('GET', `/customers/${CAMILLE}/anamnesis/history`, { json: [ANAMNESIS] });
    ws.stub.on('GET', `/customers/${CAMILLE}/exercises`, { json: [{ exercise: { name: { en: 'Reggaeton squat jump' } }, suitable: false, flags: ['KNEE'] }] });
    const res = await get(`/api/profiles/${CAMILLE}`);
    expect(res.status).toBe(200);
    expect(res.body.name).toBe('Camille Roux');
    expect(res.body.anamnesis.conditions).toEqual(['KNEE']);
    expect(res.body.history).toHaveLength(1);
    expect(res.body.history[0].screening).toBeUndefined();
    expect(res.body.fittings[0].flags).toEqual(['KNEE']);
  });

  it('are none for a client without one yet', async () => {
    ws.stub.on('GET', `/customers/${CAMILLE}/anamnesis`, { status: 404 });
    ws.stub.on('GET', `/customers/${CAMILLE}/anamnesis/history`, { json: [] });
    ws.stub.on('GET', `/customers/${CAMILLE}/exercises`, { status: 404 });
    const res = await get(`/api/profiles/${CAMILLE}`);
    expect(res.status).toBe(200);
    expect(res.body.anamnesis).toBeUndefined();
    expect(res.body.fittings).toEqual([]);
  });

  it('are reviewed by the coach as themself', async () => {
    ws.stub.on('POST', `/customers/${CAMILLE}/anamnesis/review`, { json: { version: 2, reviewed: true } });
    const res = await post(`/api/profiles/${CAMILLE}/review`)
      .send({ level: 'BEGINNER', conditions: ['KNEE'], reviewNotes: 'No jumps.', read: READ, coach: 'someone-else', consent: true });
    expect(res.status).toBe(200);
    const sent = ws.stub.received('POST', `/customers/${CAMILLE}/anamnesis/review`)[0];
    expect(sent.headers['x-pta-tenant']).toBe('lucia-nunez');
    expect(sent.body).toEqual({ level: 'BEGINNER', conditions: ['KNEE'], reviewNotes: 'No jumps.', read: READ, coach: LEA });
  });

  it('are not reviewed when the client changed theirs meanwhile', async () => {
    ws.stub.on('POST', `/customers/${CAMILLE}/anamnesis/review`,
      { status: 409, json: { status: 409, code: 'ProfileChanged', detail: 'This profile changed since you opened it.' } });
    const res = await post(`/api/profiles/${CAMILLE}/review`).send({ level: 'BEGINNER', read: READ });
    expect(res.status).toBe(409);
    expect(res.body.detail).toBe('This profile changed since you opened it.');
  });

  it('are never shown in a business the coach does not coach for', async () => {
    expect((await get('/api/profiles/20000000-0000-0000-0000-00000000000a?business=fabien-gerard')).status).toBe(404);
  });

  it('are for coaches', async () => {
    expect((await get('/api/profiles/to-review', dana)).status).toBe(403);
  });
});
