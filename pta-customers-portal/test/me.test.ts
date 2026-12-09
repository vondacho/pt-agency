import { mkdtempSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import path from 'node:path';
import request from 'supertest';
import { afterAll, beforeAll, beforeEach, describe, expect, it } from 'vitest';
import { ALICE, site, type Site } from './setup.ts';

describe('who is signed in', () => {
  let s: Site;
  beforeAll(async () => { s = await site(); });
  afterAll(() => s.stub.close());
  beforeEach(() => s.stub.reset());

  it('is no one for an anonymous visitor', async () => {
    const me = await request(s.app).get('/api/me');
    expect(me.status).toBe(200);
    expect(me.body).toEqual({ authenticated: false, linked: false, newcomer: true });
  });

  it('is a linked participant', async () => {
    const me = await request(s.app).get('/api/me').set('Cookie', s.as('alice', { given_name: 'Alice', customer_id: ALICE }));
    expect(me.body).toMatchObject({ authenticated: true, linked: true, name: 'Alice' });
  });

  it('is an account not linked yet', async () => {
    const me = await request(s.app).get('/api/me').set('Cookie', s.as('carol'));
    expect(me.body).toMatchObject({ authenticated: true, linked: false, name: 'carol' });
  });

  /** One account, a participant of each business on its own: the site knows only its own participant. */
  it("knows this business's participant from the customers claim", async () => {
    const both = s.as('alice', { customers: ['luisa-castaneda/31000000-0000-0000-0000-000000000001', `francois-marques/${ALICE}`] });
    expect((await request(s.app).get('/api/me').set('Cookie', both)).body.linked).toBe(true);
    const elsewhere = s.as('alice', { customers: ['luisa-castaneda/31000000-0000-0000-0000-000000000001'] });
    expect((await request(s.app).get('/api/me').set('Cookie', elsewhere)).body.linked).toBe(false);
  });

  it('tells whether the participant is a newcomer who may try', async () => {
    s.stub.on('GET', `/customers/${ALICE}/purchases/newcomer`, { json: { newcomer: false } });
    expect((await request(s.app).get('/api/me').set('Cookie', s.alice)).body).toMatchObject({ linked: true, newcomer: false });
    s.stub.on('GET', `/customers/${ALICE}/purchases/newcomer`, { json: { newcomer: true } });
    expect((await request(s.app).get('/api/me').set('Cookie', s.alice)).body.newcomer).toBe(true);
  });
});

/** Before the platform, a site's accounts were linked by customer_id: only the legacy business still reads it. */
describe('the legacy link', () => {
  let s: Site;
  beforeAll(async () => { s = await site({ legacyTenant: undefined }); });
  afterAll(() => s.stub.close());

  it('counts for nothing but in the legacy business', async () => {
    expect((await request(s.app).get('/api/me').set('Cookie', s.alice)).body.linked).toBe(false);
  });
});

/** The built SPA is served, client-side routes included, without shadowing the API. */
describe('the SPA', () => {
  let s: Site;
  beforeAll(async () => {
    const dist = mkdtempSync(path.join(tmpdir(), 'webui-'));
    writeFileSync(path.join(dist, 'index.html'), '<!doctype html><link rel="icon" href="/brand/favicon.ico"><app-root></app-root>');
    s = await site({ dist });
  });
  afterAll(() => s.stub.close());

  it('is served at the root and for client-side routes', async () => {
    const root = await request(s.app).get('/');
    expect([root.status, root.type]).toEqual([200, 'text/html']);
    expect(root.text).toContain('<app-root>');
    expect((await request(s.app).get('/some/client/route')).text).toContain('<app-root>');
  });

  it('does not shadow the API', async () => {
    expect((await request(s.app).get('/api/unknown')).status).toBe(404);
  });
});
