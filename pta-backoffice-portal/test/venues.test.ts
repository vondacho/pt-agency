import request from 'supertest';
import { afterAll, beforeAll, beforeEach, describe, expect, it } from 'vitest';
import { backOffice } from './setup.ts';

const STUDIO = '70000000-0000-0000-0000-000000000001';
let bo: Awaited<ReturnType<typeof backOffice>>;
let dana: string;
beforeAll(async () => {
  bo = await backOffice();
  dana = bo.as('dana', { 'francois-marques': ['staff'] });
});
afterAll(() => bo.stub.close());
beforeEach(() => bo.stub.reset());
const send = (method: 'post' | 'put' | 'delete', path: string) => request(bo.app)[method](path).set('Cookie', dana).set('X-PTA-Request', '1');

describe('the venues', () => {
  it('are changed and removed by staff', async () => {
    const venue = { name: 'Studio', address: 'Rue du Lac 1' };
    bo.stub.on('GET', `/venues/${STUDIO}`, { json: { id: STUDIO, ...venue } });
    bo.stub.on('PUT', `/venues/${STUDIO}`, { json: { id: STUDIO, ...venue } });
    bo.stub.on('DELETE', `/venues/${STUDIO}`, { status: 204 });
    expect((await send('put', `/api/venues/${STUDIO}`).send({ name: ' Studio ', address: 'Rue du Lac 1', accessNotes: ' ' })).status).toBe(200);
    expect(bo.stub.received('PUT', `/venues/${STUDIO}`)[0].body).toEqual(venue);
    expect((await send('delete', `/api/venues/${STUDIO}`)).status).toBe(204);
  });

  it('need a name, and a web address as map', async () => {
    expect((await send('post', '/api/venues').send({ address: 'Somewhere' })).status).toBe(400);
    for (const mapUrl of ['javascript:alert(1)', 'the map']) {
      expect((await send('post', '/api/venues').send({ name: 'Studio', mapUrl })).status).toBe(400);
    }
  });

  it('are in a country, or in none told', async () => {
    bo.stub.on('GET', `/venues/${STUDIO}`, { json: { id: STUDIO, name: 'Studio' } });
    bo.stub.on('PUT', `/venues/${STUDIO}`, { json: { id: STUDIO, name: 'Studio' } });
    const put = (country: unknown) => send('put', `/api/venues/${STUDIO}`).send({ name: 'Studio', country });
    expect((await put('PT')).status).toBe(200);
    expect((await put('')).status).toBe(200);
    expect(bo.stub.received('PUT', `/venues/${STUDIO}`).map((r) => (r.body as any).country)).toEqual(['PT', undefined]);
    expect((await put('Suisse')).status).toBe(400);
  });

  it('are placed on the map, or not', async () => {
    bo.stub.on('GET', `/venues/${STUDIO}`, { json: { id: STUDIO, name: 'Studio' } });
    bo.stub.on('PUT', `/venues/${STUDIO}`, { json: { id: STUDIO, name: 'Studio' } });
    const put = (position: unknown) => send('put', `/api/venues/${STUDIO}`).send({ name: 'Studio', position });
    const position = { latitude: 46.5147, longitude: 6.6219 };
    expect((await put(position)).status).toBe(200);
    expect((await put({ latitude: 0, longitude: 0 })).status).toBe(200);
    expect((await put({ latitude: null, longitude: null })).status).toBe(200);
    expect(bo.stub.received('PUT', `/venues/${STUDIO}`).map((r) => r.body))
      .toEqual([{ name: 'Studio', position }, { name: 'Studio', position: { latitude: 0, longitude: 0 } }, { name: 'Studio' }]);
    for (const bad of [{ latitude: 46.5 }, { latitude: 91, longitude: 6 }, { latitude: 46, longitude: 181 }, { latitude: '46', longitude: 6 }, 'here']) {
      expect((await put(bad)).status, JSON.stringify(bad)).toBe(400);
    }
  });

  it('are not made by changing one that does not exist', async () => {
    bo.stub.on('GET', `/venues/${STUDIO}`, { status: 404 });
    expect((await send('put', `/api/venues/${STUDIO}`).send({ name: 'Studio' })).status).toBe(404);
    expect(bo.stub.received('PUT', `/venues/${STUDIO}`)).toHaveLength(0);
  });

  it('are for staff only', async () => {
    const nobody = bo.as('eve');
    expect((await request(bo.app).get('/api/venues').set('Cookie', nobody)).status).toBe(403);
  });
});
