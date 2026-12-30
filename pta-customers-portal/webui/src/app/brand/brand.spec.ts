import { override, setLang, t } from '../i18n/i18n';
import { brand, DEFAULT_BRAND, initials, loadBrand, setBrand } from './brand';

describe('brand', () => {
  afterEach(() => {
    setBrand(DEFAULT_BRAND);
    override({});
    setLang('en');
    localStorage.removeItem('pta-lang');
  });

  it('reads the instance\'s own wording', async () => {
    const fetcher = (async (url: string) => new Response(JSON.stringify(url === '/api/brand'
      ? { name: 'Lucia Núñez', messages: '/brand/messages.json' }
      : { en: { home: { title: 'Dance with Lucia' } } }), { status: 200 })) as unknown as typeof fetch;
    await loadBrand(fetcher);
    expect(t('home.title')).toBe('Dance with Lucia');
  });

  it('reads the instance\'s brand, keeping the defaults for what it does not tell', async () => {
    const fetcher = (async () => new Response(JSON.stringify({ name: 'Fabien Gérard', languages: ['pt', 'fr'], defaultLanguage: 'pt', contact: {} }),
      { status: 200, headers: { 'Content-Type': 'application/json' } })) as unknown as typeof fetch;
    const read = await loadBrand(fetcher);
    expect(read.name).toBe('Fabien Gérard');
    expect(read.languages).toEqual(['pt', 'fr']);
    expect(read.banner).toBe('/brand/banner.svg');
    expect(brand().name).toBe('Fabien Gérard');
  });

  it('keeps the built-in brand when the server cannot tell', async () => {
    const down = (async () => { throw new TypeError('offline'); }) as unknown as typeof fetch;
    expect((await loadBrand(down)).name).toBe('Operhythm');
    const error = (async () => new Response('', { status: 503 })) as unknown as typeof fetch;
    expect((await loadBrand(error)).name).toBe('Operhythm');
  });

  it('shows initials when there is no logo', () => {
    expect(initials('Fabien Gérard')).toBe('FG');
    expect(initials('PT Agency')).toBe('PT');
    expect(initials('Lucia')).toBe('L');
  });
});
