import request from 'supertest';
import { afterAll, beforeAll, beforeEach, describe, expect, it } from 'vitest';
import { backOffice } from './setup.ts';

let bo: Awaited<ReturnType<typeof backOffice>>;
beforeAll(async () => { bo = await backOffice(); });
afterAll(() => bo.stub.close());
beforeEach(() => bo.stub.reset());

/** Who may use the back office: signed-in staff only; the SPA's own state-changing calls only. */
describe('access', () => {
  it('asks anonymous visitors to sign in', async () => {
    expect((await request(bo.app).get('/api/me')).status).toBe(401);
    expect((await request(bo.app).get('/api/articles')).status).toBe(401);
  });

  it('tells the signed-in who are not staff, and refuses them', async () => {
    const alice = bo.as('alice');
    const me = await request(bo.app).get('/api/me').set('Cookie', alice);
    expect(me.status).toBe(200);
    expect(me.body.staff).toBe(false);
    for (const path of ['/api/articles', '/api/customers', '/api/sessions', '/api/subscription-requests']) {
      expect((await request(bo.app).get(path).set('Cookie', alice)).status).toBe(403);
    }
  });

  it('knows staff', async () => {
    const me = await request(bo.app).get('/api/me').set('Cookie', bo.as('dana', { 'francois-marques': ['staff'] }));
    expect(me.status).toBe(200);
    // a back office serving one business (PTA_TENANT): its slug for a name when pta-tenant cannot tell
    expect(me.body).toMatchObject({ staff: true, name: 'dana', business: { id: 'francois-marques', name: 'francois-marques' } });
  });

  it('wants the SPA header on state-changing calls', async () => {
    const res = await request(bo.app).post('/api/articles').set('Cookie', bo.as('dana', { 'francois-marques': ['staff'] })).send({});
    expect(res.status).toBe(403);
    expect(res.body.detail).toBe('Missing X-PTA-Request header.');
  });
});

/** Staff of a business, as the platform's sign-in tells (its organization's groups): only francois-marques' here. */
describe('business roles', () => {
  it('takes staff of this business for staff here', async () => {
    const dana = bo.as('dana', { 'francois-marques': ['staff'], 'luisa-castaneda': ['staff'] });
    expect((await request(bo.app).get('/api/me').set('Cookie', dana)).body.staff).toBe(true);
  });

  it('takes staff of another business for nobody', async () => {
    const luisa = bo.as('luisa', { 'luisa-castaneda': ['staff', 'coach'] });
    expect((await request(bo.app).get('/api/me').set('Cookie', luisa)).body.staff).toBe(false);
    expect((await request(bo.app).get('/api/articles').set('Cookie', luisa)).status).toBe(403);
  });

  it('counts staff granted outside the business for nothing', async () => {
    // a realm role of the realm before the platform
    const marco = bo.as('marco', { 'francois-marques': ['coach'] }, {}, ['staff']);
    expect((await request(bo.app).get('/api/me').set('Cookie', marco)).body.staff).toBe(false);
  });

  it('lets the owner run the business, its back office too', async () => {
    const me = await request(bo.app).get('/api/me').set('Cookie', bo.as('francois', { 'francois-marques': ['owner'] }));
    expect(me.body).toMatchObject({ staff: true, owner: true });
  });
});
