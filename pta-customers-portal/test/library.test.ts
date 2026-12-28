import { randomUUID } from 'node:crypto';
import request from 'supertest';
import { afterAll, beforeAll, beforeEach, describe, expect, it } from 'vitest';
import { ALICE, site, type Site } from './setup.ts';

const WARM_UP = randomUUID();
const OTHER = randomUUID();
const REFUNDED = randomUUID();
const FILE = randomUUID();
const PACK = randomUUID();
const SQUAT = '70000000-0000-0000-0000-000000000001';

describe('what the participant bought to open online', () => {
  let s: Site;
  beforeAll(async () => { s = await site(); });
  afterAll(() => s.stub.close());
  const order = (article: string, more: object) => ({ id: randomUUID(), article, articleName: 'Bought', status: 'ACTIVATED', digital: true, paidAt: '2026-12-27T09:00:00Z', ...more });
  beforeEach(() => {
    s.stub.reset();
    s.stub.on('GET', `/customers/${ALICE}/orders`, { json: [
      order(WARM_UP, {}), order(OTHER, { digital: false }), order(REFUNDED, { status: 'REFUNDED' })] });
    s.stub.on('GET', `/articles/${WARM_UP}`, { json: { id: { id: WARM_UP }, name: { content: 'Warm-up' }, translations: { fr: { name: 'Échauffement' } },
      contents: [{ id: FILE, title: 'The plan', fileName: 'Plan été.mp3', contentType: 'audio/mpeg', size: 6 },
        { id: randomUUID(), title: 'The video', url: 'https://vimeo.com/76979871' }] } });
    s.stub.on('GET', `/customers/${ALICE}/packs`, { json: [{ pack: PACK, title: { en: 'At home' }, order: randomUUID(), at: '2026-12-26T09:00:00Z',
      exercises: [{ id: SQUAT, name: { en: 'Squat' }, author: 'fabien', visibility: 'FOR_SALE', pictures: [{ name: '1.jpg' }] }] }] });
    for (const article of [WARM_UP, OTHER, REFUNDED]) {
      s.stub.on('GET', `/articles/${article}/contents/${FILE}`, { body: Buffer.from('ID3abc'), type: 'audio/mpeg' });
    }
  });
  const file = (article: string) => request(s.app).get(`/api/me/library/products/${article}/files/${FILE}`).set('Cookie', s.alice);

  it('lists the digital products and packs they paid for', async () => {
    const mine = await request(s.app).get('/api/me/library').set('Cookie', s.alice);
    expect(mine.status).toBe(200);
    expect(mine.body.products).toHaveLength(1);
    expect(mine.body.products[0]).toMatchObject({ id: WARM_UP, name: 'Warm-up', names: { fr: 'Échauffement' },
      contents: [{ id: FILE, title: 'The plan', size: 6 }, { title: 'The video', url: 'https://vimeo.com/76979871' }] });
    expect(mine.body.packs[0]).toMatchObject({ id: PACK, title: { en: 'At home' } });
    expect(mine.body.packs[0].exercises).toEqual([{ id: SQUAT, name: { en: 'Squat' }, pictures: [{ name: '1.jpg' }] }]);
  });

  it('still lists a product removed from the shop, and says what cannot be read', async () => {
    s.stub.on('GET', `/articles/${WARM_UP}`, { status: 404 });
    const mine = await request(s.app).get('/api/me/library').set('Cookie', s.alice);
    expect(mine.body.products).toMatchObject([{ name: 'Bought', contents: [] }]);
    expect(mine.body.missing).toEqual([]);
    s.stub.on('GET', `/articles/${WARM_UP}`, { status: 500 });
    const packsOnly = await request(s.app).get('/api/me/library').set('Cookie', s.alice);
    expect(packsOnly.body).toMatchObject({ products: [], packs: [{ id: PACK }], missing: ['products'] });
    s.stub.on('GET', `/customers/${ALICE}/packs`, { status: 500 });
    expect((await request(s.app).get('/api/me/library').set('Cookie', s.alice)).status).toBe(502);
    s.stub.on('GET', `/articles/${WARM_UP}`, { status: 404 });
    const productsOnly = await request(s.app).get('/api/me/library').set('Cookie', s.alice);
    expect(productsOnly.body).toMatchObject({ products: [{ id: WARM_UP }], packs: [], missing: ['packs'] });
  });

  it('opens a file they bought, whole or by parts', async () => {
    const whole = await file(WARM_UP);
    expect([whole.status, whole.type, whole.headers['content-length']]).toEqual([200, 'audio/mpeg', '6']);
    expect(whole.headers['content-disposition']).toBe("inline; filename*=UTF-8''Plan%20%C3%A9t%C3%A9.mp3");
    expect(whole.headers['x-content-type-options']).toBe('nosniff');
    const part = await file(WARM_UP).set('Range', 'bytes=3-');
    expect([part.status, part.headers['content-range'], part.body.toString()]).toEqual([206, 'bytes 3-5/6', 'abc']);
    const beyond = await file(WARM_UP).set('Range', 'bytes=9-');
    expect([beyond.status, beyond.headers['content-range']]).toEqual([416, 'bytes */6']);
  });

  it('opens no file they did not buy, or were given their money back for', async () => {
    expect((await file(OTHER)).status).toBe(404);
    expect((await file(REFUNDED)).status).toBe(404);
    expect(s.stub.received('GET', `/articles/${OTHER}/contents/${FILE}`)).toHaveLength(0);
    expect((await request(s.app).get(`/api/me/library/products/${WARM_UP}/files/${FILE}`)).status).toBe(401);
    const bob = s.as('bob');
    expect((await request(s.app).get(`/api/me/library/products/${WARM_UP}/files/${FILE}`).set('Cookie', bob)).status).toBe(403);
  });

  it('sees the pictures of the exercises they bought only', async () => {
    s.stub.on('GET', `/exercises/${SQUAT}/pictures/1.jpg`, { body: Buffer.from([0xff, 0xd8, 0xff]), type: 'image/jpeg' });
    const picture = await request(s.app).get(`/api/me/library/exercises/${SQUAT}/pictures/1.jpg`).set('Cookie', s.alice);
    expect([picture.status, picture.type]).toEqual([200, 'image/jpeg']);
    expect((await request(s.app).get(`/api/me/library/exercises/${randomUUID()}/pictures/1.jpg`).set('Cookie', s.alice)).status).toBe(404);
  });
});
