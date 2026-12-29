import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';

import { Me } from '../sessions/session.model';
import { setLang } from './i18n';
import { LanguageTold } from './language-told';

describe('the language told to the business', () => {
  let http: HttpTestingController;

  async function visit(me: Me) {
    TestBed.resetTestingModule();
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    http = TestBed.inject(HttpTestingController);
    TestBed.inject(LanguageTold);
    TestBed.tick();
    http.expectOne('/api/me').flush(me);
    await settled();
  }
  async function settled() {
    await Promise.resolve();
    await new Promise(done => setTimeout(done));
    TestBed.tick();
  }
  const alice: Me = { authenticated: true, linked: true, name: 'Alice' };

  beforeEach(() => { sessionStorage.clear(); setLang('en'); });
  afterEach(() => { http.verify(); sessionStorage.clear(); setLang('en'); localStorage.removeItem('pta-lang'); });

  it('is told once per visit, then when it changes', async () => {
    await visit(alice);
    const first = http.expectOne('/api/me/language');
    expect(first.request.body).toEqual({ language: 'en' });
    first.flush(null, { status: 204, statusText: 'No Content' });
    await visit(alice);
    http.expectNone('/api/me/language');

    setLang('de');
    await settled();
    const changed = http.expectOne('/api/me/language');
    expect(changed.request.body).toEqual({ language: 'de' });
    changed.flush(null, { status: 204, statusText: 'No Content' });
  });

  it('is told again when it could not be', async () => {
    await visit(alice);
    http.expectOne('/api/me/language').flush(null, { status: 502, statusText: 'Bad Gateway' });
    await visit(alice);
    http.expectOne('/api/me/language').flush(null, { status: 204, statusText: 'No Content' });
  });

  it('is nobody’s for a visitor, and told anew by who signs in next', async () => {
    sessionStorage.setItem('pta-lang-told', 'en');
    await visit({ authenticated: false, linked: false });
    http.expectNone('/api/me/language');
    await visit(alice);
    http.expectOne('/api/me/language').flush(null, { status: 204, statusText: 'No Content' });
  });
});
