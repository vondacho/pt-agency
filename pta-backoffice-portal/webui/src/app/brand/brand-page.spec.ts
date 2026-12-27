import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';

import { BrandPage } from './brand-page';
import { Brand } from './brand.service';

describe('BrandPage', () => {
  let http: HttpTestingController;

  const brand: Brand = {
    name: 'CMT Lausanne', languages: ['fr', 'en'], defaultLanguage: 'fr',
    tagline: { fr: 'Centre de Massages' }, subline: {}, contact: { place: 'Prilly', email: 'zora@example.ch' },
    links: [{ label: 'Instagram', url: 'https://instagram.com/cmt' }], bannerSeconds: null,
    texts: { fr: { 'home.title': 'Prendre soin de soi' }, en: {} },
    logo: { name: 'logo.png', size: 2048, width: 160, height: 160 },
    banners: [{ name: 'banner-1.jpg', size: 80_000, width: 443, height: 590, position: '50% 22%' }],
    maxBanners: 9,
  };

  async function settle(fixture: { detectChanges(): void }) {
    await new Promise(r => setTimeout(r));
    TestBed.tick();
    fixture.detectChanges();
  }

  async function render() {
    TestBed.configureTestingModule({ providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()] });
    http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(BrandPage);
    fixture.detectChanges();
    http.expectOne('/api/brand').flush(brand);
    await settle(fixture);
    return { fixture, page: fixture.nativeElement as HTMLElement };
  }

  function type(page: HTMLElement, name: string, value: string) {
    const field = page.querySelector<HTMLInputElement | HTMLTextAreaElement>(`[name="${name}"]`)!;
    field.value = value;
    field.dispatchEvent(new Event('input'));
  }

  function choose(input: HTMLInputElement, files: File[]) {
    Object.defineProperty(input, 'files', { value: files, configurable: true });
    input.dispatchEvent(new Event('change'));
  }

  it('shows the logo and the header pictures, and saves the words of each language', async () => {
    const { fixture, page } = await render();
    expect(page.querySelector<HTMLImageElement>('.brand-logo-preview')!.getAttribute('src')).toBe('/api/brand/pictures/logo.png?v=0');
    expect(page.querySelector('[data-position="banner-1.jpg"]')!.textContent).toContain('50% 22%');
    expect(page.querySelector<HTMLInputElement>('[name="tagline"]')!.value).toBe('Centre de Massages');
    expect(page.querySelector<HTMLInputElement>('[name="home.title"]')!.value).toBe('Prendre soin de soi');

    expect([...page.querySelectorAll('form .panel h2')].map(h => h.textContent)).toEqual(['Words', 'Contact', 'Links', 'Slideshow']);
    type(page, 'home.intro', 'Massages à Prilly.');
    page.querySelector<HTMLButtonElement>('[data-lang="en"]')!.click();
    fixture.detectChanges();
    expect(page.querySelector<HTMLInputElement>('[name="tagline"]')!.value).toBe('');
    type(page, 'tagline', 'Massage Centre');
    type(page, 'place', 'Prilly (Lausanne)');
    page.querySelector<HTMLButtonElement>('button[type="submit"]')!.click();

    const put = http.expectOne(r => r.method === 'PUT' && r.url === '/api/brand');
    expect(put.request.body).toEqual({
      tagline: { fr: 'Centre de Massages', en: 'Massage Centre' }, subline: {},
      contact: { place: 'Prilly (Lausanne)', email: 'zora@example.ch' },
      links: [{ label: 'Instagram', url: 'https://instagram.com/cmt' }], bannerSeconds: null,
      texts: { fr: { 'home.title': 'Prendre soin de soi', 'home.intro': 'Massages à Prilly.' }, en: {} },
    });
    put.flush({ ...brand, tagline: put.request.body.tagline });
    await settle(fixture);
    expect(page.querySelector('[role="status"]')?.textContent).toContain('Your brand is saved');
  });

  it('saves the part of a header picture kept in view where it is clicked', async () => {
    const { fixture, page } = await render();
    const aim = page.querySelector<HTMLButtonElement>('[data-aim="banner-1.jpg"]')!;
    aim.getBoundingClientRect = () => ({ left: 0, top: 0, width: 200, height: 100 }) as DOMRect;
    aim.dispatchEvent(new MouseEvent('click', { clientX: 50, clientY: 80 }));
    const put = http.expectOne(r => r.method === 'PUT' && r.url === '/api/brand');
    expect(put.request.body).toEqual({ positions: { 'banner-1.jpg': '25% 80%' } });
    put.flush({ ...brand, banners: [{ ...brand.banners[0], position: '25% 80%' }] });
    await settle(fixture);
    expect(page.querySelector('[data-position="banner-1.jpg"]')!.textContent).toContain('25% 80%');
    expect(page.querySelector<HTMLElement>('.brand-marker')!.style.left).toBe('25%');
  });

  it('adds the pictures chosen after the others, one by one, and leaves out what is no picture', async () => {
    const { fixture, page } = await render();
    const one = new File([new Uint8Array([0xff, 0xd8, 0xff])], 'studio.jpg', { type: 'image/jpeg' });
    const two = new File([new Uint8Array([0xff, 0xd8, 0xff])], 'massage.jpg', { type: 'image/jpeg' });
    choose(page.querySelector<HTMLInputElement>('[data-add-banners]')!, [one, new File(['x'], 'notes.txt', { type: 'text/plain' }), two]);
    await vi.waitFor(() => {
      const post = http.expectOne(r => r.method === 'POST' && r.url === '/api/brand/banners');
      expect(post.request.body).toBe(one);
      post.flush({ ...brand, banners: [...brand.banners, { name: 'banner-2.jpg', size: 3 }] });
    });
    await vi.waitFor(() => {
      const post = http.expectOne(r => r.method === 'POST' && r.url === '/api/brand/banners');
      expect(post.request.body).toBe(two);
      post.flush({ ...brand, banners: [...brand.banners, { name: 'banner-2.jpg', size: 3 }, { name: 'banner-3.jpg', size: 3 }] });
    });
    await settle(fixture);
    expect(page.querySelectorAll('.brand-banner').length).toBe(3);
    expect(page.querySelector('[role="status"]')?.textContent).toContain('2 header picture(s) added');
    http.expectNone(r => r.method === 'POST');
  });

  it('takes a PNG logo as it is, and removes it at the second click', async () => {
    const { fixture, page } = await render();
    const png = new File([new Uint8Array([0x89, 0x50, 0x4e, 0x47])], 'logo.png', { type: 'image/png' });
    choose(page.querySelector<HTMLInputElement>('[data-logo]')!, [png]);
    await vi.waitFor(() => {
      const put = http.expectOne(r => r.method === 'PUT' && r.url === '/api/brand/logo');
      expect(put.request.body).toBe(png);
      put.flush(brand);
    });
    await settle(fixture);
    expect(page.querySelector<HTMLImageElement>('.brand-logo-preview')!.getAttribute('src')).toBe('/api/brand/pictures/logo.png?v=1');

    const remove = page.querySelector<HTMLButtonElement>('[data-remove-logo]')!;
    remove.click();
    fixture.detectChanges();
    expect(remove.textContent?.trim()).toBe('Really remove');
    http.expectNone(r => r.method === 'DELETE');
    remove.click();
    http.expectOne(r => r.method === 'DELETE' && r.url === '/api/brand/logo').flush({ ...brand, logo: undefined });
    await settle(fixture);
    expect(page.querySelector('.brand-logo .empty')?.textContent).toContain('No logo');
  });
});
