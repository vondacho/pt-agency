import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter, TitleStrategy } from '@angular/router';

import { ptaRequestHeader } from './api';
import { App } from './app';
import { configure, setLang } from './i18n/i18n';
import { I18nTitleStrategy } from './i18n/i18n-title.strategy';

describe('App', () => {
  let http: HttpTestingController;

  async function render(me: { name: string; staff: boolean; owner?: boolean; business?: { id: string; name: string }; languages?: string[]; defaultLanguage?: string }, pending = 0) {
    const fixture = TestBed.createComponent(App);
    fixture.detectChanges();
    http.expectOne('/api/me').flush(me);
    http.match('/api/subscription-requests').forEach(r => r.flush(Array.from({ length: pending }, (_, i) => ({ id: `r${i}` }))));
    http.match('/api/orders/to-collect').forEach(r => r.flush([]));
    await fixture.whenStable();
    fixture.detectChanges();
    return fixture.nativeElement as HTMLElement;
  }

  afterEach(() => {
    configure(null, 'en');
    setLang('en');
    localStorage.removeItem('pta-lang');
  });

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideRouter([]), { provide: TitleStrategy, useClass: I18nTitleStrategy }, provideHttpClient(withInterceptors([ptaRequestHeader])), provideHttpClientTesting()],
    });
    http = TestBed.inject(HttpTestingController);
  });

  it('offers the staff their areas, with the number of requests waiting', async () => {
    const page = await render({ name: 'Dana Weber', staff: true }, 2);
    expect([...page.querySelectorAll('.main-nav a')].map(a => a.textContent?.replace(/\s+/g, ' ').trim()))
      .toEqual(['Articles', 'Requests 2', 'Customers', 'Sessions', 'Instructors', 'Venues', 'Payments']);
    expect(page.querySelector('.account .me')?.textContent).toBe('Dana Weber');
    expect(page.querySelector('.no-access')).toBeNull();
  });

  it('offers the owner the marketplace and the brand too', async () => {
    const page = await render({ name: 'François Marques', staff: true, owner: true }, 0);
    expect([...page.querySelectorAll('.main-nav a')].map(a => a.textContent?.replace(/\s+/g, ' ').trim()))
      .toEqual(['Articles', 'Requests', 'Customers', 'Sessions', 'Instructors', 'Venues', 'Payments', 'Marketplace', 'Brand']);
  });

  it('names the business whose back office it is', async () => {
    const page = await render({ name: 'Dana Weber', staff: true, business: { id: 'luisa-castaneda', name: 'Luisa Castañeda' } });
    expect(page.querySelector('.brand-name')?.textContent).toContain('Luisa Castañeda');
    // the business's header, as on its sign-in pages: its picture and its logo; its initials when it has no logo
    expect(page.querySelector<HTMLElement>('.site-header.has-banner')?.style.getPropertyValue('--pta-banner')).toContain('/brand/banner');
    const logo = page.querySelector<HTMLImageElement>('img.logo')!;
    expect(logo.getAttribute('src')).toBe('/brand/logo');
    logo.dispatchEvent(new Event('error'));
    await new Promise(r => setTimeout(r));
    TestBed.tick();
    expect(page.querySelector('img.logo')).toBeNull();
    expect(page.querySelector('.logo')?.textContent?.trim()).toBe('LC');
    // the page title (I18nTitleStrategy): the business's name, in the language
    TestBed.inject(TitleStrategy);
    TestBed.tick();
    expect(document.title).toBe('Back office · Luisa Castañeda');
  });

  it('tells someone who is not staff they have no access', async () => {
    const page = await render({ name: 'Alice Martin', staff: false });
    expect(page.querySelector('.no-access h1')?.textContent).toBe('No access to the back office');
    expect(page.querySelector('.main-nav')).toBeNull();
  });
  it('speaks the business\'s languages, switched in the header', async () => {
    const page = await render({ name: 'Dana Weber', staff: true, business: { id: 'luisa-castaneda', name: 'Luisa Castañeda' },
      languages: ['fr', 'de'], defaultLanguage: 'fr' }, 1);
    expect([...page.querySelectorAll('.langs .lang')].map(b => b.textContent)).toEqual(['FR', 'DE']);
    // the browser's English is not offered: the business's default
    expect(page.querySelector('.lang[aria-pressed="true"]')?.textContent).toBe('FR');
    expect([...page.querySelectorAll('.main-nav a')].map(a => a.textContent?.replace(/\s+/g, ' ').trim()))
      .toEqual(['Articles', 'Demandes 1', 'Clients', 'Séances', 'Coachs', 'Lieux', 'Paiements']);
    (page.querySelector('.lang[lang="de"]') as HTMLButtonElement).click();
    await new Promise(r => setTimeout(r));
    TestBed.tick();
    expect(page.querySelector('.sign')?.textContent).toBe('Abmelden');
  });

  it('folds the menu and the controls under the menu button, which opens and closes them', async () => {
    const fixture = TestBed.createComponent(App);
    fixture.detectChanges();
    http.expectOne('/api/me').flush({ name: 'Dana Weber', staff: true });
    http.match('/api/subscription-requests').forEach(r => r.flush([]));
    http.match('/api/orders/to-collect').forEach(r => r.flush([]));
    await fixture.whenStable();
    fixture.detectChanges();
    const page = fixture.nativeElement as HTMLElement;
    const toggle = page.querySelector<HTMLButtonElement>('.menu-toggle')!;
    const header = page.querySelector('.site-header')!;
    expect(toggle.getAttribute('aria-expanded')).toBe('false');
    expect(toggle.getAttribute('aria-controls')).toBe('main-menu header-tools');
    expect(toggle.getAttribute('aria-label')).toBe('Menu');
    toggle.click();
    fixture.detectChanges();
    expect(toggle.getAttribute('aria-expanded')).toBe('true');
    expect(toggle.getAttribute('aria-label')).toBe('Close the menu');
    expect(header.classList).toContain('is-open');
    // choosing a page closes it, and so does Escape
    page.querySelector('#main-menu')!.dispatchEvent(new MouseEvent('click', { bubbles: true }));
    fixture.detectChanges();
    expect(header.classList).not.toContain('is-open');
    toggle.click();
    fixture.detectChanges();
    document.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape' }));
    fixture.detectChanges();
    expect(toggle.getAttribute('aria-expanded')).toBe('false');
  });
});
