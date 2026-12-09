import { randomUUID } from 'node:crypto';
import request from 'supertest';
import { afterAll, beforeAll, beforeEach, describe, expect, it } from 'vitest';
import { ALICE, site, type Site } from './setup.ts';

const SQUAT = '70000000-0000-0000-0000-000000000001';
const SPA = { 'X-PTA-Request': '1' };

describe("the participant's programmes and training profile", () => {
  let s: Site;
  beforeAll(async () => { s = await site(); });
  afterAll(() => s.stub.close());
  beforeEach(() => {
    s.stub.reset();
    s.stub.on('GET', `/customers/${ALICE}/programs/followed`, { json: [{
      program: { id: 'p1', customer: ALICE, title: 'Strong back', weeks: 6, status: 'ASSIGNED', author: 'francois',
        sessions: [{ name: 'A', blocks: [{ exercise: SQUAT, sets: 3, reps: 10 }] }] },
      exercises: { [SQUAT]: { id: SQUAT, name: { en: 'Goblet squat' }, author: 'francois', visibility: 'PRIVATE',
        contraindications: ['KNEE'], pictures: [{ name: '1.jpg' }] } },
    }] });
  });

  it('reads their programmes with what they need of the exercises', async () => {
    const mine = await request(s.app).get('/api/me/programs').set('Cookie', s.alice);
    expect(mine.status).toBe(200);
    expect(mine.body[0]).toMatchObject({ title: 'Strong back', sessions: [{ blocks: [{ reps: 10 }] }] });
    expect(mine.body[0].author).toBeUndefined();
    expect(mine.body[0].customer).toBeUndefined();
    expect(mine.body[0].exercises[SQUAT]).toEqual({ id: SQUAT, name: { en: 'Goblet squat' }, pictures: [{ name: '1.jpg' }] });
  });

  it('sees the pictures of their exercises only', async () => {
    s.stub.on('GET', `/exercises/${SQUAT}/pictures/1.jpg`, { body: Buffer.from([0xff, 0xd8, 0xff]), type: 'image/jpeg' });
    const picture = await request(s.app).get(`/api/me/programs/exercises/${SQUAT}/pictures/1.jpg`).set('Cookie', s.alice);
    expect([picture.status, picture.type]).toEqual([200, 'image/jpeg']);
    const other = randomUUID();
    expect((await request(s.app).get(`/api/me/programs/exercises/${other}/pictures/1.jpg`).set('Cookie', s.alice)).status).toBe(404);
    expect(s.stub.received('GET', `/exercises/${other}/pictures/1.jpg`)).toHaveLength(0);
  });

  it('reads their profile without the coach notes', async () => {
    s.stub.on('GET', `/customers/${ALICE}/anamnesis`, { json: { version: 2, level: 'BEGINNER',
      review: { coach: 'marco', at: '2026-12-02T10:00:00Z', notes: 'Watch the knee' } } });
    const mine = await request(s.app).get('/api/me/training-profile').set('Cookie', s.alice);
    expect(mine.body).toEqual({ version: 2, level: 'BEGINNER', review: { at: '2026-12-02T10:00:00Z' } });
  });

  it('has none yet', async () => {
    s.stub.on('GET', `/customers/${ALICE}/anamnesis`, { status: 404 });
    expect((await request(s.app).get('/api/me/training-profile').set('Cookie', s.alice)).status).toBe(204);
  });

  it('submits only their answers, for themself', async () => {
    s.stub.on('PUT', `/customers/${ALICE}/anamnesis`, { json: { version: 1 } });
    const saved = await request(s.app).put('/api/me/training-profile').set('Cookie', s.alice).set(SPA)
      .send({ level: 'BEGINNER', consent: true, coach: 'me', reviewNotes: 'fine' });
    expect([saved.status, saved.body.version]).toEqual([200, 1]);
    expect(s.stub.received('PUT', `/customers/${ALICE}/anamnesis`)[0].body).toEqual({ level: 'BEGINNER', consent: true });
  });

  it('says why answers are refused', async () => {
    s.stub.on('PUT', `/customers/${ALICE}/anamnesis`, { status: 400, type: 'application/problem+json',
      json: { status: 400, detail: 'The consent to the processing of health data is required.' } });
    const saved = await request(s.app).put('/api/me/training-profile').set('Cookie', s.alice).set(SPA).send({ level: 'BEGINNER' });
    expect([saved.status, saved.body.detail]).toEqual([400, 'The consent to the processing of health data is required.']);
  });

  it('erases it from the site only', async () => {
    s.stub.on('DELETE', `/customers/${ALICE}/anamnesis`, { status: 204 });
    expect((await request(s.app).delete('/api/me/training-profile').set('Cookie', s.alice)).status).toBe(403);
    expect((await request(s.app).delete('/api/me/training-profile').set('Cookie', s.alice).set(SPA)).status).toBe(204);
    expect(s.stub.received('DELETE', `/customers/${ALICE}/anamnesis`)).toHaveLength(1);
  });

  it('needs signing in', async () => {
    expect((await request(s.app).get('/api/me/training-profile')).status).toBe(401);
    expect((await request(s.app).get('/api/me/programs')).status).toBe(401);
    expect(s.stub.received('GET', `/customers/${ALICE}/programs/followed`)).toHaveLength(0);
  });
});
