import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';

import { ptaRequestHeader } from './api';
import { App } from './app';
import { Me } from './auth/auth.service';
import { configure, setLang } from './i18n/i18n';

describe('App', () => {
  let http: HttpTestingController;

  async function render(me: Me) {
    const fixture = TestBed.createComponent(App);
    fixture.detectChanges();
    http.expectOne('/api/me').flush(me);
    await fixture.whenStable();
    fixture.detectChanges();
    return fixture.nativeElement as HTMLElement;
  }

  const lucia = { id: 'lucia-nunez', name: 'Lucia Núñez', offerings: ['GROUP_CLASSES', 'PASSES'] };

  afterEach(() => {
    // back to English for the other specs
    configure(null, 'en');
    setLang('en');
    localStorage.removeItem('pta-lang');
  });

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideRouter([]), provideHttpClient(withInterceptors([ptaRequestHeader])), provideHttpClientTesting()],
    });
    http = TestBed.inject(HttpTestingController);
  });

  it('offers a coach of the business their agenda, in the business it is', async () => {
    const page = await render({ name: 'Léa Dubois', coach: true, business: lucia, instructor: { id: 'i1', name: 'Léa Dubois' } });
    // Lucia's business offers no appointments: nothing to be available for
    expect([...page.querySelectorAll('.main-nav a')].map(a => a.textContent?.trim())).toEqual(['Agenda', 'Profiles', 'Programmes', 'Library', 'Invitations', 'Gifts']);
    expect(page.querySelector('.account .me')?.textContent).toBe('Léa Dubois');
    expect(page.querySelector('.brand-name')?.textContent).toContain('Lucia Núñez');
    // the business's header, as on its sign-in pages: its picture and its logo; its initials when it has no logo
    expect(page.querySelector<HTMLElement>('.site-header.has-banner')?.style.getPropertyValue('--pta-banner')).toContain('/brand/banner');
    const logo = page.querySelector<HTMLImageElement>('img.logo')!;
    expect(logo.getAttribute('src')).toBe('/brand/logo');
    logo.dispatchEvent(new Event('error'));
    await new Promise(r => setTimeout(r));
    TestBed.tick();
    expect(page.querySelector('img.logo')).toBeNull();
    expect(page.querySelector('.logo')?.textContent?.trim()).toBe('LN');
    expect(document.title).toBe('Coach workspace · Lucia Núñez');
    expect(page.querySelector('.no-access')).toBeNull();
  });

  it('tells a coach who does not coach for this business so', async () => {
    const page = await render({ name: 'Marco Rossi', coach: true, business: lucia, instructor: null });
    expect(page.querySelector('.no-access h1')?.textContent).toBe('Not a coach of Lucia Núñez');
    expect(page.querySelector('.main-nav')).toBeNull();
  });

  it('tells someone who is not a coach they have no access', async () => {
    const page = await render({ name: 'Alice Martin', coach: false, business: lucia });
    expect(page.querySelector('.no-access h1')?.textContent).toBe('No access to the coach workspace');
    expect(page.querySelector('.main-nav')).toBeNull();
  });

  it('tells a coach of another business only so', async () => {
    const page = await render({ name: 'Marco Rossi', coach: false, coachElsewhere: true, business: lucia });
    expect(page.querySelector('.no-access h1')?.textContent).toBe('Not a coach of Lucia Núñez');
  });

  it('does not take a workspace that does not answer for a refusal, and asks again', async () => {
    const fixture = TestBed.createComponent(App);
    fixture.detectChanges();
    http.expectOne('/api/me').flush(null, { status: 502, statusText: 'Bad Gateway' });
    await fixture.whenStable();
    fixture.detectChanges();
    const page = fixture.nativeElement as HTMLElement;
    expect(page.querySelector('.no-access h1')?.textContent).toBe('The coach workspace is temporarily unavailable');
    page.querySelector<HTMLButtonElement>('.no-access button')!.click();
    TestBed.tick();
    http.expectOne('/api/me').flush({ name: 'Léa Dubois', coach: true, business: lucia, instructor: { id: 'i1', name: 'Léa Dubois' } });
    await fixture.whenStable();
    fixture.detectChanges();
    expect(page.querySelector('.no-access')).toBeNull();
    expect(page.querySelector('.main-nav')).not.toBeNull();
  });

  it('offers the availability where the business takes appointments', async () => {
    const page = await render({ name: 'Léa Dubois', coach: true, instructor: { id: 'i1', name: 'Léa Dubois' },
      business: { id: 'fabien-gerard', name: 'Fabien Gérard', offerings: ['APPOINTMENTS', 'PASSES'] } });
    expect([...page.querySelectorAll('.main-nav a')].map(a => a.textContent?.trim())).toEqual(['Agenda', 'Availability', 'Profiles', 'Programmes', 'Library', 'Invitations', 'Gifts']);
  });
  it('speaks the business\'s languages, switched in the header and kept', async () => {
    const fixture = TestBed.createComponent(App);
    fixture.detectChanges();
    http.expectOne('/api/me').flush({ name: 'Léa Dubois', coach: true, business: { ...lucia, offerings: ['APPOINTMENTS'] },
      instructor: { id: 'i1', name: 'Léa Dubois' }, languages: ['fr', 'en'], defaultLanguage: 'fr' });
    await fixture.whenStable();
    fixture.detectChanges();
    const page = fixture.nativeElement as HTMLElement;
    const switches = [...page.querySelectorAll<HTMLButtonElement>('.langs .lang')];
    expect(switches.map(b => b.textContent)).toEqual(['FR', 'EN']);
    // the browser's language, as it is offered
    expect(page.querySelector('.lang[aria-pressed="true"]')?.textContent).toBe('EN');

    switches[0].click();
    await fixture.whenStable();
    fixture.detectChanges();
    expect([...page.querySelectorAll('.main-nav a')].map(a => a.textContent?.trim())).toEqual(['Agenda', 'Disponibilités', 'Profils', 'Programmes', 'Bibliothèque', 'Invitations', 'Cadeaux']);
    expect(page.querySelector('.sign')?.textContent).toBe('Se déconnecter');
    expect(page.querySelector('.lang[aria-pressed="true"]')?.textContent).toBe('FR');
    expect(localStorage.getItem('pta-lang')).toBe('fr');
    expect(document.documentElement.lang).toBe('fr');
  });

  it('shows no switch for a business with one language', async () => {
    const page = await render({ name: 'Léa Dubois', coach: true, business: lucia, instructor: { id: 'i1', name: 'Léa Dubois' },
      languages: ['de'], defaultLanguage: 'de' });
    expect(page.querySelector('.langs')).toBeNull();
    expect([...page.querySelectorAll('.main-nav a')].map(a => a.textContent?.trim())).toEqual(['Agenda', 'Profile', 'Programme', 'Bibliothek', 'Einladungen', 'Geschenke']);
    expect(page.querySelector('.sign')?.textContent).toBe('Abmelden');
    expect(document.title).toBe('Coach-Bereich · Lucia Núñez');
  });

  it('folds the menu and the controls under the menu button, which opens and closes them', async () => {
    const fixture = TestBed.createComponent(App);
    fixture.detectChanges();
    http.expectOne('/api/me').flush({ name: 'Léa Dubois', coach: true, business: lucia, instructor: { id: 'i1', name: 'Léa Dubois' } });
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
