import request from 'supertest';
import { afterAll, beforeAll, beforeEach, describe, expect, it } from 'vitest';
import { backOffice } from './setup.ts';

const MATS = '80000000-0000-0000-0000-000000000001';
const STUDIO = '70000000-0000-0000-0000-000000000001';
let bo: Awaited<ReturnType<typeof backOffice>>;
let dana: string;
beforeAll(async () => {
  bo = await backOffice();
  dana = bo.as('dana', { 'francois-marques': ['staff'] });
});
afterAll(() => bo.stub.close());
beforeEach(() => bo.stub.reset());
const call = (method: 'get' | 'post' | 'put' | 'delete', path: string, body?: object, cookie = dana) =>
  request(bo.app)[method](path).set('Cookie', cookie).set('X-PTA-Request', '1').send(body);
const added = { kind: 'ADDED', venue: STUDIO, health: 'GOOD', quantity: 3 };

describe('equipment', () => {
  it('is the staff’s', async () => {
    for (const cookie of [bo.as('lea', { 'francois-marques': ['coach'] }), bo.as('luisa', { 'luisa-castaneda': ['staff', 'owner'] })]) {
      for (const [method, path] of [['get', ''], ['post', ''], ['get', `/${MATS}`], ['put', `/${MATS}`], ['delete', `/${MATS}`], ['post', `/${MATS}/entries`]] as const) {
        expect((await call(method, `/api/equipment${path}`, method === 'get' ? undefined : { name: 'x', ...added }, cookie)).status).toBe(403);
      }
    }
  });

  it('is listed and shown with its history, without the accounts', async () => {
    bo.stub.on('GET', '/equipment', { json: [{ id: MATS, name: 'Mats', archived: false, stock: [] }] });
    bo.stub.on('GET', `/equipment/${MATS}`, { json: { id: MATS, name: 'Mats', archived: false, stock: [{ venue: STUDIO, health: 'GOOD', quantity: 3 }] } });
    bo.stub.on('GET', `/equipment/${MATS}/entries`, { json: [{ id: 'e', kind: 'ADDED', quantity: 3, by: { role: 'STAFF', id: 'account-of-dana', name: 'Dana' } }, { id: 'f', kind: 'MOVED', quantity: 1 }] });
    expect((await call('get', '/api/equipment')).body).toHaveLength(1);
    const { body } = await call('get', `/api/equipment/${MATS}`);
    expect(body.entries.map((e: any) => e.by ?? null)).toEqual(['Dana', null]);
    expect(JSON.stringify(body)).not.toContain('account-of-dana');
    expect(bo.stub.received('GET', '/equipment')[0].headers['x-pta-tenant']).toBe('francois-marques');
  });

  it('is changed in the name of who is signed in', async () => {
    bo.stub.on('POST', `/equipment/${MATS}/entries`, { json: { id: MATS, stock: [] } });
    const sent = async (cookie: string) => {
      expect((await call('post', `/api/equipment/${MATS}/entries`, { ...added, note: ' New ', by: { role: 'OWNER', id: 'someone', name: 'Else' } }, cookie)).status).toBe(201);
      return bo.stub.received('POST', `/equipment/${MATS}/entries`).at(-1)!.body as any;
    };
    const body = await sent(dana);
    expect(body).toMatchObject({ ...added, note: 'New', by: { role: 'STAFF' } });
    expect(body.by.id).not.toBe('someone');
    expect((await sent(bo.as('francois', { 'francois-marques': ['staff', 'owner'] }))).by.role).toBe('OWNER');
  });

  it('refuses what makes no sense, and says why the service refuses', async () => {
    const path = `/api/equipment/${MATS}/entries`;
    for (const wrong of [{ kind: 'STOLEN' }, { quantity: 1.5 }, { quantity: -1 }, { quantity: '3' }, { kind: null }, { health: 'NEW' }]) {
      expect((await call('post', path, { ...added, ...wrong })).status).toBe(400);
    }
    expect((await call('post', '/api/equipment', { name: ' ' })).status).toBe(400);
    expect(bo.stub.received('POST', `/equipment/${MATS}/entries`)).toHaveLength(0);
    bo.stub.on('POST', `/equipment/${MATS}/entries`, { status: 409, json: { code: 'NotEnoughEquipment', detail: 'Mats: there are only 2 there.' } });
    const refused = await call('post', path, { ...added, kind: 'REMOVED', reason: 'LOST' });
    expect([refused.status, refused.body.code, refused.body.detail]).toEqual([409, 'NotEnoughEquipment', 'Mats: there are only 2 there.']);
  });

  it('is changed only when it exists', async () => {
    bo.stub.on('GET', `/equipment/${MATS}`, { status: 404, json: { code: 'EntityNotFound', detail: 'x' } });
    expect((await call('put', `/api/equipment/${MATS}`, { name: 'Mats' })).status).toBe(404);
    expect(bo.stub.received('PUT', `/equipment/${MATS}`)).toHaveLength(0);
  });

  it('counts in the classes’ needs, checked before they are sent', async () => {
    const path = `/api/equipment-needs/${STUDIO}`;
    const need = { equipment: MATS, quantity: 1, per: 'PARTICIPANT' };
    bo.stub.on('PUT', `/equipment-needs/${STUDIO}`, { json: { article: STUDIO, needs: [need] } });
    for (const needs of [undefined, [null], [{ ...need, quantity: 0 }], [{ ...need, per: 'HEAD' }], [{ ...need, per: null }]]) {
      expect((await call('put', path, { needs })).status).toBe(400);
    }
    expect(bo.stub.received('PUT', `/equipment-needs/${STUDIO}`)).toHaveLength(0);
    expect((await call('put', path, { needs: [{ ...need, since: '2020-01-01' }] })).status).toBe(200);
    expect(bo.stub.received('PUT', `/equipment-needs/${STUDIO}`)[0].body).toEqual({ needs: [need] });
    const coach = bo.as('lea', { 'francois-marques': ['coach'] });
    for (const p of ['equipment-needs', 'equipment-shortages', 'equipment-reports', `equipment/${MATS}/usage`]) {
      expect((await call('get', `/api/${p}`, undefined, coach)).status).toBe(403);
    }
  });

  it('passes the days on', async () => {
    bo.stub.on('GET', '/equipment-shortages', { json: [] });
    bo.stub.on('GET', `/equipment/${MATS}/usage`, { json: { sessions: 1 } });
    expect((await call('get', '/api/equipment-shortages?from=2026-12-28&to=2027-01-03')).status).toBe(200);
    expect(Object.fromEntries(bo.stub.received('GET', '/equipment-shortages')[0].query)).toEqual({ from: '2026-12-28', to: '2027-01-03' });
    expect((await call('get', `/api/equipment/${MATS}/usage?from=2026-12-01&to=2026-12-27`)).body.sessions).toBe(1);
  });

  it('settles a coach’s report in the name of who is signed in', async () => {
    const report = '90000000-0000-0000-0000-000000000001';
    bo.stub.on('GET', '/equipment-reports', { json: [{ id: report, equipment: MATS, by: { role: 'COACH', id: 'account-of-lea', name: 'Léa' } }] });
    const { body } = await call('get', '/api/equipment-reports');
    expect(body[0].by).toBe('Léa');
    expect(JSON.stringify(body)).not.toContain('account-of-lea');
    const path = `/equipment-reports/${report}/settlement`;
    bo.stub.on('POST', path, { json: { id: report, outcome: 'HEALTH' } });
    const change = { kind: 'HEALTH', health: 'GOOD', toHealth: 'TO_REPAIR', quantity: 1, venue: STUDIO };
    expect((await call('post', `/api${path}`, { change })).body).toEqual({ id: report, outcome: 'HEALTH' });
    expect((await call('post', `/api${path}`, {})).status).toBe(200);
    const [first, second] = bo.stub.received('POST', path).map((r) => r.body as any);
    expect(first).toMatchObject({ change, by: { role: 'STAFF' } });
    expect(second.change ?? null).toBeNull();
    expect((await call('post', `/api${path}`, { change: { ...change, quantity: 'x' } })).status).toBe(400);
  });
});
