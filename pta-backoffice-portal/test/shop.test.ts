import { plusDays, today } from '@pta/portal-kit';
import request from 'supertest';
import { afterAll, beforeAll, beforeEach, describe, expect, it } from 'vitest';
import { backOffice } from './setup.ts';

const PASS = '50000000-0000-0000-0000-000000000001';
const SUMMER = '50000000-0000-0000-0000-000000000006';
let bo: Awaited<ReturnType<typeof backOffice>>;
let dana: string;
beforeAll(async () => {
  bo = await backOffice();
  dana = bo.as('dana', { 'francois-marques': ['staff'] });
});
afterAll(() => bo.stub.close());

function article(id: string, name: string, from: string, to: string | null, ...profile: string[]) {
  return {
    id: { id }, name: { content: name }, description: { content: `About ${name}` },
    validity: to == null ? { from } : { from, to }, price: { value: 1200.0 }, profile: profile.map((name) => ({ name })),
    grants: [{ name: 'SESSION' }], quota: null,
  };
}
const day = today();
const yearAgo = plusDays(day, -365);
beforeEach(() => {
  bo.stub.reset();
  bo.stub.on('GET', '/articles', { json: [
    article(SUMMER, 'Summer pass', yearAgo, plusDays(day, -30), 'SUBSCRIPTION'),
    article(PASS, 'Unlimited pass', yearAgo, null, 'SUBSCRIPTION', 'ONE_YEAR')] });
  bo.stub.on('GET', `/articles/${PASS}`, { json: article(PASS, 'Unlimited pass', yearAgo, null, 'SUBSCRIPTION') });
});
const post = (path: string) => request(bo.app).post(path).set('Cookie', dana).set('X-PTA-Request', '1');

describe('the articles', () => {
  it('are listed by name with whether they are on sale', async () => {
    const res = await request(bo.app).get('/api/articles').set('Cookie', dana);
    expect(res.status).toBe(200);
    expect(res.body.map((a: any) => a.name)).toEqual(['Summer pass', 'Unlimited pass']);
    expect(res.body.map((a: any) => a.onSale)).toEqual([false, true]);
    expect(res.body[1].profile).toEqual(['ONE_YEAR', 'SUBSCRIPTION']);
    expect(res.body[1].price).toBe(1200);
  });

  it('are sent to the shop in its format', async () => {
    bo.stub.on('POST', '/articles', { status: 201, json: { id: PASS } });
    const res = await post('/api/articles').send({
      name: 'Unlimited pass', description: 'A year', validFrom: day, price: 1200,
      profile: ['subscription', 'ONE_YEAR'], grants: ['SESSION'], quotaMax: null });
    expect(res.status).toBe(201);
    expect(res.body.id).toBe(PASS);
    const sent = bo.stub.received('POST', '/articles')[0].body;
    expect(sent).toMatchObject({ name: { content: 'Unlimited pass' }, description: { content: 'A year' }, validity: { from: day },
      price: { value: 1200 }, grants: [{ name: 'SESSION' }] });
    expect(sent.profile).toEqual(expect.arrayContaining([{ name: 'SUBSCRIPTION' }, { name: 'ONE_YEAR' }]));
  });

  it('hold the files and links of a digital product', async () => {
    const id = '61000000-0000-0000-0000-000000000004';
    const file = '61000000-0000-0000-0001-000000000002';
    bo.stub.on('POST', `/articles/${id}/contents/files`, { status: 201, json: { id: file, title: 'Plan', contentType: 'application/pdf', size: 9 } });
    const added = await post(`/api/articles/${id}/contents/files?name=Plan.pdf`).set('Content-Type', 'application/pdf').send(Buffer.from('%PDF-1.7 '));
    expect([added.status, added.body.title]).toEqual([201, 'Plan']);
    const [sent] = bo.stub.received('POST', `/articles/${id}/contents/files`);
    expect(sent.query.get('name')).toBe('Plan.pdf');
    const big = await post(`/api/articles/${id}/contents/files?name=big.mp4`).set('Content-Type', 'video/mp4').send(Buffer.alloc(25 * 1024 * 1024 + 1));
    expect(big.status).toBe(413);

    bo.stub.on('POST', `/articles/${id}/contents/links`, { status: 400, json: { detail: 'A video is linked by its address, starting with https://.' } });
    const link = await post(`/api/articles/${id}/contents/links`).send({ title: 'Video', url: 'vimeo.com/1', id: 'x' });
    expect([link.status, link.body.detail]).toEqual([400, 'A video is linked by its address, starting with https://.']);
    expect(bo.stub.received('POST', `/articles/${id}/contents/links`)[0].body).toEqual({ title: 'Video', url: 'vimeo.com/1' });

    bo.stub.on('GET', `/articles/${id}/contents/${file}`, { body: Buffer.from('%PDF-1.7 '), type: 'application/pdf' });
    const opened = await request(bo.app).get(`/api/articles/${id}/contents/${file}`).set('Cookie', dana);
    expect([opened.status, opened.type]).toEqual([200, 'application/pdf']);
    bo.stub.on('DELETE', `/articles/${id}/contents/${file}`, { status: 204 });
    expect((await request(bo.app).delete(`/api/articles/${id}/contents/${file}`).set('Cookie', dana).set('X-PTA-Request', '1')).status).toBe(204);
  });

  it('are not removed once customers bought what they hold', async () => {
    const id = '61000000-0000-0000-0000-000000000004';
    const contents = [{ id: '61000000-0000-0000-0001-000000000001', title: 'Video', url: 'https://vimeo.com/76979871' }];
    bo.stub.on('GET', `/articles/${id}`, { json: { ...article(id, 'Warm-up', yearAgo, null, 'DIGITAL'), contents } });
    bo.stub.on('DELETE', `/articles/${id}`, { status: 204 });
    const remove = (force: boolean) => request(bo.app).delete(`/api/articles/${id}?force=${force}`).set('Cookie', dana).set('X-PTA-Request', '1');
    bo.stub.on('GET', `/articles/${id}/sold`, { json: { sold: true } });
    expect((await remove(true)).status).toBe(409);
    bo.stub.on('GET', `/articles/${id}/sold`, { status: 500 });
    expect((await remove(true)).status).toBe(502);
    expect(bo.stub.received('DELETE', `/articles/${id}`)).toHaveLength(0);
    expect((await remove(false)).status).toBe(204);
    bo.stub.on('GET', `/articles/${id}/sold`, { json: { sold: false } });
    expect((await remove(true)).status).toBe(204);
  });

  it('sell one of the packs of exercises of the business', async () => {
    const pack = '73000000-0000-0000-0000-000000000011';
    bo.stub.on('GET', '/packs', { json: [{ id: pack, title: { fr: 'Cardio latino' }, exercises: ['a', 'b'], price: 19 }] });
    const packs = await request(bo.app).get('/api/articles/packs').set('Cookie', dana);
    expect(packs.body).toEqual([{ id: pack, title: { fr: 'Cardio latino' }, exercises: 2 }]);
    bo.stub.on('POST', '/articles', { status: 201, json: { id: PASS } });
    await post('/api/articles').send({ name: 'Latin', description: 'Dance', validFrom: day, price: 15, profile: ['EXERCISES'], grants: [], pack });
    expect(bo.stub.received('POST', '/articles')[0].body).toMatchObject({ pack, profile: [{ name: 'EXERCISES' }] });
  });

  it('are sold out or not, kept when a change says nothing of it', async () => {
    const id = '61000000-0000-0000-0000-000000000003';
    bo.stub.on('GET', `/articles/${id}`, { json: { ...article(id, 'T-shirt', yearAgo, null, 'PRODUCT'), soldOut: true } });
    bo.stub.on('PUT', `/articles/${id}`, { status: 204 });
    const put = (more: object) => request(bo.app).put(`/api/articles/${id}`).set('Cookie', dana).set('X-PTA-Request', '1')
      .send({ name: 'T-shirt', description: 'Cotton', validFrom: day, price: 35, profile: ['PRODUCT'], ...more });
    expect((await put({ soldOut: false })).body.soldOut).toBe(true); // as the shop then answers
    await put({});
    const [first, second] = bo.stub.received('PUT', `/articles/${id}`).map((r) => r.body);
    expect(first.soldOut).toBe(false);
    expect(second).not.toHaveProperty('soldOut');
  });

  it('are translated, keeping the translations when a change says nothing of them', async () => {
    const translations = { en: { name: 'Year pass', description: 'A year', objectives: ['Breathe'], level: 'All levels', prerequisites: 'None', whatToBring: 'A mat' } };
    bo.stub.on('GET', `/articles/${PASS}`, { json: { ...article(PASS, 'Abonnement', yearAgo, null, 'SUBSCRIPTION'), translations } });
    bo.stub.on('PUT', `/articles/${PASS}`, { status: 204 });
    const put = (more: object) => request(bo.app).put(`/api/articles/${PASS}`).set('Cookie', dana).set('X-PTA-Request', '1')
      .send({ name: 'Abonnement', description: 'Un an', validFrom: day, price: 1200, profile: ['SUBSCRIPTION'], ...more });
    expect((await put({ translations })).body.translations).toEqual(translations);
    expect((await put({})).status).toBe(200);
    const [first, second] = bo.stub.received('PUT', `/articles/${PASS}`).map((r) => r.body);
    expect(first.translations).toEqual(translations);
    expect(second).not.toHaveProperty('translations');
    for (const wrong of [[], 'en', { english: {} }, { en: 'Year pass' }, { en: { name: 3 } }, { en: { objectives: 'Breathe' } }, { en: { level: 1 } }]) {
      expect((await put({ translations: wrong })).status).toBe(400);
    }
  });

  it('are refused incomplete before reaching the shop', async () => {
    const res = await post('/api/articles').send({ name: 'Nameless' });
    expect(res.status).toBe(400);
    expect(res.body.detail).toBe('Name, description, first day on sale and price are required.');
    expect(bo.stub.received('POST', '/articles')).toHaveLength(0);
  });

  it("relay the shop's refusal with its reason", async () => {
    bo.stub.on('POST', '/articles', { status: 409, type: 'application/problem+json', body: JSON.stringify({
      status: 409, code: 'AlreadyExisting', detail: 'Article Unlimited pass already exists.' }) });
    const res = await post('/api/articles').send({ name: 'Unlimited pass', description: 'A year', validFrom: '2026-01-01', price: 1 });
    expect(res.status).toBe(409);
    expect(res.body.detail).toBe('Article Unlimited pass already exists.');
  });

  it('are closed or removed', async () => {
    bo.stub.on('DELETE', `/articles/${PASS}`, { status: 204 });
    const remove = (query: string) => request(bo.app).delete(`/api/articles/${PASS}${query}`).set('Cookie', dana).set('X-PTA-Request', '1');
    expect((await remove('')).status).toBe(204);
    expect((await remove('?force=true')).status).toBe(204);
    expect(bo.stub.received('DELETE', `/articles/${PASS}`).map((r) => r.query.get('force'))).toEqual(['false', 'true']);
  });

  it('are a 502 when the shop is down', async () => {
    bo.stub.on('GET', '/articles', { status: 500 });
    const res = await request(bo.app).get('/api/articles').set('Cookie', dana);
    expect(res.status).toBe(502);
    expect(res.body.detail).toBe('The articles are temporarily unavailable.');
  });

  it('keep how they are booked as an appointment when changed, while they are individual sessions', async () => {
    const id = '10000000-0000-0000-0000-000000000001';
    const appointment = { durationMinutes: 60, formats: [{ format: 'HOME', price: 110 }], maxPeople: 1, equipmentIncluded: true };
    bo.stub.on('GET', `/articles/${id}`, { json: { ...article(id, 'Personal training', yearAgo, null, 'SESSION', 'PERSONAL_TRAINING'), appointment } });
    bo.stub.on('PUT', `/articles/${id}`, { status: 204 });
    const change = async (...profile: string[]) => {
      const res = await request(bo.app).put(`/api/articles/${id}`).set('Cookie', dana).set('X-PTA-Request', '1')
        .send({ name: 'Personal training', description: 'One to one', validFrom: day, price: 95, profile, grants: [] });
      expect(res.status).toBe(200);
      return bo.stub.received('PUT', `/articles/${id}`).at(-1)!.body.appointment;
    };
    expect(await change('SESSION', 'PERSONAL_TRAINING')).toEqual(appointment);
    expect(await change('SESSION', 'MASSAGE')).toEqual(appointment);
    expect(await change('SESSION', 'COURSE')).toBeUndefined();
    expect(await change('PASS')).toBeUndefined();
  });

  it("sell one of the business's programme templates", async () => {
    const template = '72000000-0000-0000-0000-000000000011';
    const created = '61000000-0000-0000-0000-000000000009';
    bo.stub.on('GET', '/programs', { json: [{ id: template, title: 'Dance fit, 4 weeks', weeks: 4 }] }, { templates: 'true' });
    const programs = await request(bo.app).get('/api/articles/programs').set('Cookie', dana);
    expect(programs.body).toEqual([{ id: template, title: 'Dance fit, 4 weeks', weeks: 4 }]);
    bo.stub.on('POST', '/articles', { status: 201, json: { id: created } });
    bo.stub.on('GET', `/articles/${created}`, { json: {
      id: { id: created }, name: { content: 'Dance fit' }, description: { content: '4 weeks' }, validity: { from: '2026-01-01' },
      price: { value: 39.0 }, profile: [{ name: 'PROGRAM' }], grants: [], program: template } });
    const res = await post('/api/articles').send({
      name: 'Dance fit', description: '4 weeks', validFrom: '2026-01-01', price: 39, profile: ['PROGRAM'], grants: [], program: template });
    expect(res.status).toBe(201);
    expect(res.body.program).toBe(template);
    expect(bo.stub.received('POST', '/articles')[0].body.program).toBe(template);
  });
});
