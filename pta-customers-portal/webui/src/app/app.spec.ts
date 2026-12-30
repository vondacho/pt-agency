import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';

import { App } from './app';
import { DEFAULT_BRAND, setBrand } from './brand/brand';
import { configure, LANGS, setLang } from './i18n/i18n';
import { Me } from './sessions/session.model';

describe('App', () => {
  let http: HttpTestingController;

  async function render(me: Me, venues: unknown[] = []) {
    const fixture = TestBed.createComponent(App);
    fixture.detectChanges();
    http.expectOne('/api/me').flush(me);
    http.expectOne('/api/venues').flush(venues);
    await fixture.whenStable();
    fixture.detectChanges();
    return fixture.nativeElement as HTMLElement;
  }

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()] });
    http = TestBed.inject(HttpTestingController);
    // the business knows the language already
    sessionStorage.setItem('pta-lang-told', 'en');
  });

  afterEach(() => {
    http.verify();
    setLang('en');
    localStorage.removeItem('pta-lang');
    sessionStorage.clear();
    setBrand(DEFAULT_BRAND);
    configure(LANGS, 'en');
  });

  it("shows the instance's brand: logo, name, own tagline, links; no switch for a single language", async () => {
    setBrand({
      ...DEFAULT_BRAND,
      name: 'Fabien Gérard',
      logo: '/brand/logo.svg',
      tagline: { pt: 'Invista na sua saúde' },
      links: [{ label: 'Instagram', url: 'https://www.instagram.com/example' }],
    });
    configure(['pt'], 'pt');
    const page = await render({ authenticated: false, linked: false });
    expect(page.querySelector('.brand img.logo')?.getAttribute('src')).toBe('/brand/logo.svg');
    expect(page.querySelector('.brand-name')?.textContent).toBe('Fabien Gérard');
    expect(page.querySelector('.tagline')?.textContent).toBe('Invista na sua saúde');
    expect(page.querySelector('.langs')).toBeNull();
    expect(page.querySelector('.account .sign')?.textContent?.trim()).toBe('Iniciar sessão');
    expect(page.querySelector('footer a[href="https://www.instagram.com/example"]')?.textContent).toBe('Instagram');
    expect(page.querySelector('footer .copyright')?.textContent).toContain('Fabien Gérard');
  });

  it('switches the language from the header: the page follows', async () => {
    const page = await render({ authenticated: false, linked: false });
    const switches = [...page.querySelectorAll<HTMLButtonElement>('.langs button')];
    expect(switches.map(b => b.textContent?.trim())).toEqual(['FR', 'EN', 'ES', 'PT', 'DE']);
    expect(switches[1].getAttribute('aria-pressed')).toBe('true');

    switches[0].click();
    TestBed.tick();
    expect(switches[0].getAttribute('aria-pressed')).toBe('true');
    expect([...page.querySelectorAll('.main-nav a')].map(a => a.textContent?.trim())).toEqual(['Réserver', 'Séances', 'Boutique']);
    expect(page.querySelector('.account .sign')?.textContent?.trim()).toBe('Se connecter');
    expect(document.documentElement.lang).toBe('fr');

    switches[2].click();
    TestBed.tick();
    expect(page.querySelector('.account .sign')?.textContent?.trim()).toBe('Iniciar sesión');

    switches[3].click();
    TestBed.tick();
    expect([...page.querySelectorAll('.main-nav a')].map(a => a.textContent?.trim())).toEqual(['Reservar', 'Sessões', 'Loja']);
    expect(document.documentElement.lang).toBe('pt');
  });

  it('lays the page out as a header, the content and a footer', async () => {
    const page = await render({ authenticated: false, linked: false });
    const canvas = page.querySelector('.canvas')!;
    expect([...canvas.children].map(zone => zone.tagName.toLowerCase())).toEqual(['header', 'main', 'footer']);
    expect(page.querySelector('header .tagline')?.textContent).toBeTruthy();
  });

  it('offers Sessions and Shop, no more Home, in the main menu', async () => {
    const page = await render({ authenticated: true, name: 'Alice Martin', linked: true });
    expect([...page.querySelectorAll('.main-nav a')].map(a => a.textContent?.trim())).toEqual(['Book', 'Sessions', 'Shop']);
  });

  it('leads to the venues once the business has one', async () => {
    const page = await render({ authenticated: false, linked: false }, [{ id: 'v1', name: 'Studio' }]);
    expect(page.querySelector('.main-nav a[href="/venues"]')?.textContent?.trim()).toBe('Venues');
    expect(page.querySelector('footer a[href="/venues"]')).not.toBeNull();
  });

  it("leads to the participant's space from their name", async () => {
    const page = await render({ authenticated: true, name: 'Alice Martin', linked: true });
    const me = page.querySelector<HTMLAnchorElement>('.account .me')!;
    expect(me.getAttribute('href')).toBe('/');
    expect(me.querySelector('.initials')?.textContent).toBe('AM');
    expect(me.querySelector('.name')?.textContent).toBe('Alice Martin');
    expect(me.getAttribute('aria-label')).toBe('Alice Martin, my space');
    expect(page.textContent).not.toContain('Hello');
  });

  it('invites visitors to sign in', async () => {
    const page = await render({ authenticated: false, linked: false });
    expect(page.querySelector('.account .me')).toBeNull();
    expect(page.querySelector('.account a[href^="/login?pta_mode="]')?.textContent).toContain('Sign in');
  });

  it('has the usual links in the footer', async () => {
    const page = await render({ authenticated: true, name: 'Alice', linked: true });
    const links = [...page.querySelectorAll('footer a')].map(a => [a.textContent?.trim(), a.getAttribute('href')]);
    expect(links).toEqual([
      ['Sessions', '/sessions'],
      ['Subscriptions and passes', '/shop'],
      ['My space', '/'],
      ['Profile', '/me/profile'],
      ['Sign out', '/logout'],
      ['Contact', '/contact'],
      ['Terms of use', '/terms'],
      ['Privacy policy', '/privacy'],
    ]);
    expect(page.querySelector('footer .copyright')?.textContent).toContain(`© ${new Date().getFullYear()} Operhythm`);
  });

  it('switches between daylight and night mode from the header', async () => {
    localStorage.removeItem('pta-theme');
    const page = await render({ authenticated: false, linked: false });
    const button = page.querySelector<HTMLButtonElement>('header button.theme')!;
    const before = button.getAttribute('aria-label');
    expect(before).toMatch(/^Switch to (daylight|night) mode$/);

    button.click();
    const after = document.documentElement.dataset['theme'];
    expect(after).toBe(before === 'Switch to night mode' ? 'dark' : 'light');
    expect(localStorage.getItem('pta-theme')).toBe(after);
    localStorage.removeItem('pta-theme');
    delete document.documentElement.dataset['theme'];
  });

  it('fades several banners into each other, each loaded one step before it shows', async () => {
    vi.useFakeTimers();
    try {
      setBrand({ ...DEFAULT_BRAND, bannerSeconds: 5, banners: [
        { url: '/brand/banner-1.jpg', position: '50% 30%' }, { url: '/brand/banner-2.jpg' }, { url: '/brand/banner-3.jpg' }] });
      const fixture = TestBed.createComponent(App);
      fixture.detectChanges();
      http.expectOne('/api/me').flush({ authenticated: false, linked: false });
      http.expectOne('/api/venues').flush([]);
      TestBed.tick();
      fixture.detectChanges();
      const page = fixture.nativeElement as HTMLElement;
      const banners = () => [...page.querySelectorAll<HTMLElement>('.banners .banner')];
      const shown = () => banners().findIndex(b => b.classList.contains('is-shown'));

      expect(banners().map(b => b.style.backgroundImage)).toEqual(['url("/brand/banner-1.jpg")', 'url("/brand/banner-2.jpg")', '']);
      expect(banners()[0].style.backgroundPosition).toBe('50% 30%');
      expect(shown()).toBe(0);

      vi.advanceTimersByTime(5000);
      fixture.detectChanges();
      expect(shown()).toBe(1);
      expect(banners()[2].style.backgroundImage).toBe('url("/brand/banner-3.jpg")');

      vi.advanceTimersByTime(10000);
      fixture.detectChanges();
      expect(shown()).toBe(0);
      fixture.destroy();
    } finally {
      vi.useRealTimers();
    }
  });

  it('shows a single banner without changing it', async () => {
    const page = await render({ authenticated: false, linked: false });
    const banners = page.querySelectorAll('.banners .banner');
    expect(banners.length).toBe(1);
    expect(banners[0].classList.contains('is-shown')).toBe(true);
  });

  it('shows the whole picture from its corner, the pictures waiting meanwhile', async () => {
    vi.useFakeTimers();
    try {
      setBrand({ ...DEFAULT_BRAND, bannerSeconds: 5, banners: [
        { url: '/brand/banner-1.jpg', width: 1920, height: 963 }, { url: '/brand/banner-2.jpg', width: 1080, height: 810 }] });
      const fixture = TestBed.createComponent(App);
      fixture.detectChanges();
      http.expectOne('/api/me').flush({ authenticated: false, linked: false });
      http.expectOne('/api/venues').flush([]);
      TestBed.tick();
      fixture.detectChanges();
      const page = fixture.nativeElement as HTMLElement;
      const header = page.querySelector('.site-header') as HTMLElement;
      const toggle = page.querySelector('.picture-toggle') as HTMLButtonElement;
      expect(toggle.getAttribute('aria-label')).toBe('Show the whole picture');

      toggle.click();
      fixture.detectChanges();
      expect(header.classList.contains('is-expanded')).toBe(true);
      expect(header.style.aspectRatio).toBe('1920 / 963');
      expect(toggle.getAttribute('aria-pressed')).toBe('true');

      vi.advanceTimersByTime(15000);
      fixture.detectChanges();
      expect(page.querySelector('.banner.is-shown')?.getAttribute('style')).toContain('banner-1.jpg');

      toggle.click();
      fixture.detectChanges();
      expect(header.style.aspectRatio).toBe('');
      vi.advanceTimersByTime(5000);
      fixture.detectChanges();
      expect(page.querySelector('.banner.is-shown')?.getAttribute('style')).toContain('banner-2.jpg');
      fixture.destroy();
    } finally {
      vi.useRealTimers();
    }
  });

  it('offers no full view for a picture of unknown size', async () => {
    const page = await render({ authenticated: false, linked: false });
    expect(page.querySelector('.picture-toggle')).toBeNull();
  });
});
