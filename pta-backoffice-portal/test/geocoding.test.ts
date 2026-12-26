import request from 'supertest';
import { afterAll, beforeAll, beforeEach, describe, expect, it } from 'vitest';
import { Stub } from '@pta/portal-kit/testing';
import { Geocoder } from '../src/geocoding.ts';
import { backOffice } from './setup.ts';

const FOUND = [{ display_name: 'Rue du Lac 12, Lausanne', lat: '46.5172', lon: '6.6291' }];
let geo: Stub;
let bo: Awaited<ReturnType<typeof backOffice>>;
let dana: string;
beforeAll(async () => {
  geo = await Stub.start();
  bo = await backOffice(undefined, { geocoderUrl: `${geo.url}/search?key=k`, map: { tiles: 'https://tiles.test/{z}/{x}/{y}.png', attribution: 'Test maps' } });
  dana = bo.as('dana', { 'francois-marques': ['staff'] });
});
afterAll(async () => {
  await geo.close();
  await bo.stub.close();
});
beforeEach(() => geo.reset());

describe('an address', () => {
  const find = (query: Record<string, string>, who = dana) => request(bo.app).get('/api/geocode').query(query).set('Cookie', who);

  it('is looked up by the server, which says what it is and keeps the answer', async () => {
    geo.on('GET', '/search', { json: FOUND });
    const places = await find({ q: ' Rue du Lac  12, Lausanne ', lang: 'fr' });
    expect(places.body).toEqual([{ label: 'Rue du Lac 12, Lausanne', latitude: 46.5172, longitude: 6.6291 }]);
    expect((await find({ q: 'rue du lac 12, lausanne', lang: 'fr' })).body).toHaveLength(1);
    const asked = geo.received('GET', '/search');
    expect(asked).toHaveLength(1);
    expect(Object.fromEntries(asked[0].query)).toEqual({ key: 'k', q: 'Rue du Lac 12, Lausanne', format: 'jsonv2', limit: '5' });
    expect(asked[0].headers['user-agent']).toBe('pt-agency-backoffice');
    expect(asked[0].headers['accept-language']).toBe('fr');
  });

  it('is needed, and for staff only', async () => {
    expect((await find({ q: ' ' })).status).toBe(400);
    expect((await find({ q: 'Lausanne' }, bo.as('eve'))).status).toBe(403);
    expect(geo.received('GET', '/search')).toHaveLength(0);
  });

  it('that cannot be looked up leaves the pin to place by hand', async () => {
    geo.on('GET', '/search', { status: 500 });
    const failed = await find({ q: 'Bern' });
    expect([failed.status, failed.body.detail]).toEqual([502, expect.stringContaining('by hand')]);
    // not kept: asked again
    geo.on('GET', '/search', { json: [] });
    expect((await find({ q: 'Bern' })).body).toEqual([]);
  });
});

describe('the geocoder', () => {
  it('is asked once per interval at most, and not by too many at once', async () => {
    geo.on('GET', '/search', { json: FOUND });
    const geocoder = new Geocoder(`${geo.url}/search`, 60);
    const start = performance.now();
    await Promise.all(['a', 'b', 'c', 'a'].map((q) => geocoder.find(q, 'en')));
    expect(performance.now() - start).toBeGreaterThanOrEqual(115);
    expect(geo.received('GET', '/search')).toHaveLength(3);
    const many = await Promise.allSettled([1, 2, 3, 4, 5, 6].map((q) => geocoder.find(`street ${q}`, 'en')));
    expect(many.map((r) => r.status)).toEqual([...Array(5).fill('fulfilled'), 'rejected']);
  });

  it('is not waited for forever', async () => {
    // nothing answers there
    await expect(new Geocoder('http://127.0.0.1:9/search', 0, 200).find('a', 'en')).rejects.toMatchObject({ status: 502 });
  });
});

describe('the map settings', () => {
  it('tell the page what to draw with, and whether addresses are looked up', async () => {
    const settings = await request(bo.app).get('/api/map').set('Cookie', dana);
    expect(settings.body).toEqual({ tiles: 'https://tiles.test/{z}/{x}/{y}.png', attribution: 'Test maps', search: true });
    const without = await backOffice();
    const cookie = without.as('dana', { 'francois-marques': ['staff'] });
    expect((await request(without.app).get('/api/map').set('Cookie', cookie)).body).toEqual({ attribution: 'Test maps', search: false });
    expect((await request(without.app).get('/api/geocode?q=Bern').set('Cookie', cookie)).status).toBe(404);
    await without.stub.close();
  });
});
