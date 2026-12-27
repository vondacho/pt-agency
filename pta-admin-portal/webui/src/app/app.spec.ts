import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';

import { ptaRequestHeader } from './api';
import { App } from './app';
import { configure, setLang } from './i18n/i18n';

describe('App', () => {
  let http: HttpTestingController;

  async function render(me: { name: string; operator: boolean; languages?: string[]; defaultLanguage?: string }) {
    const fixture = TestBed.createComponent(App);
    fixture.detectChanges();
    http.expectOne('/api/me').flush(me);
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
      providers: [provideRouter([]), provideHttpClient(withInterceptors([ptaRequestHeader])), provideHttpClientTesting()],
    });
    http = TestBed.inject(HttpTestingController);
  });

  it('offers the operator the businesses and the fees', async () => {
    const page = await render({ name: 'Olga Brun', operator: true });
    expect([...page.querySelectorAll('.main-nav a')].map(a => a.textContent?.trim())).toEqual(['Businesses', 'Fees']);
    expect(page.querySelector('.brand')?.textContent?.replace(/\s+/g, ' ').trim()).toBe('ACAdmin console');
    expect(page.querySelector('.account .me')?.textContent).toBe('Olga Brun');
  });

  it('tells someone who is not the operator they have no access', async () => {
    const page = await render({ name: 'Dana Weber', operator: false });
    expect(page.querySelector('.no-access h1')?.textContent).toBe('No access to the console');
    expect(page.querySelector('.main-nav')).toBeNull();
  });
  it('speaks the console\'s languages, switched in the header', async () => {
    const page = await render({ name: 'Olga Brun', operator: true, languages: ['fr', 'en', 'pt'], defaultLanguage: 'en' });
    expect([...page.querySelectorAll('.langs .lang')].map(b => b.textContent)).toEqual(['FR', 'EN', 'PT']);
    (page.querySelector('.lang[lang="pt"]') as HTMLButtonElement).click();
    await new Promise(r => setTimeout(r));
    TestBed.tick();
    expect(document.documentElement.lang).toBe('pt');
    expect(document.title).toBe('Consola de administração · PT Agency');
  });
});
