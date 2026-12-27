import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';

import { lang, setLang } from '../i18n/i18n';
import { ptaRequestHeader } from '../sessions/booking-actions.service';
import { Me } from '../sessions/session.model';
import { InvitationNotice } from './invitation-notice';
import { InvitationPage } from './invitation-page';

const settle = async () => { for (let i = 0; i < 5; i++) await new Promise(r => setTimeout(r)); };
const kept = () => localStorage.getItem('pta-invitation');

describe('Invitation', () => {
  let http: HttpTestingController;

  beforeEach(() => {
    localStorage.removeItem('pta-invitation');
    TestBed.configureTestingModule({
      providers: [provideRouter([{ path: 'invitation', component: InvitationPage }]), provideHttpClient(withInterceptors([ptaRequestHeader])), provideHttpClientTesting()],
    });
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    setLang('en');
    localStorage.removeItem('pta-lang');
  });

  async function open(url: string, me: Me, offer?: object) {
    const harness = await RouterTestingHarness.create(url);
    http.expectOne('/api/me').flush(me);
    if (offer) {
      const call = http.expectOne('/api/invitations/lookup');
      expect(call.request.body).toEqual({ token: 'the-token' });
      call.flush(offer);
    }
    await settle();
    harness.detectChanges();
    await settle();
    return harness.routeNativeElement!;
  }
  const visitor: Me = { authenticated: false, linked: false, newcomer: true };
  const sent = { state: 'SENT', inviter: 'Lia', sessions: [{ id: 'zumba', name: 'Zumba' }] };

  it('welcomes who is invited, and keeps the link out of the address', async () => {
    const page = await open('/invitation#the-token', visitor, sent);
    expect(page.querySelector('h1')?.textContent).toContain('Lia invites you to');
    expect(page.querySelector('li')?.textContent).toBe('Zumba');
    expect(page.querySelector('.action')?.getAttribute('href')).toMatch(/^\/login\?/);
    expect(kept()).toBe('{"token":"the-token"}');
    expect(TestBed.inject(Router).url).toBe('/invitation');
  });

  it('speaks the e-mail’s language, and keeps it for signing in', async () => {
    const page = await open('/invitation#the-token', visitor, { ...sent, language: 'de' });
    expect(lang()).toBe('de');
    expect(page.querySelector('.action')?.getAttribute('href')).toContain('ui_locales=de');
    expect(localStorage.getItem('pta-lang')).toBe('de');
  });

  it('leaves the visitor the language they chose', async () => {
    setLang('fr');
    await open('/invitation#the-token', visitor, { ...sent, language: 'de' });
    expect(lang()).toBe('fr');
  });

  it('is not for a client, whose browser keeps nothing', async () => {
    const page = await open('/invitation#the-token', { authenticated: true, linked: true, name: 'Alice', newcomer: false }, sent);
    expect(page.textContent).toContain('You are a client already');
    expect(kept()).toBeNull();
  });

  it('says when the link was used', async () => {
    const page = await open('/invitation#the-token', visitor, { state: 'USED', inviter: 'Lia', sessions: [] });
    expect(page.textContent).toContain('it works only once');
    expect(kept()).toBeNull();
  });

  it('says so without a link', async () => {
    expect((await open('/invitation', visitor)).textContent).toContain('no longer open');
  });

  it('asks again for the free session that could not be given', async () => {
    localStorage.setItem('pta-invitation', '{"token":"the-token","session":"zumba","outcome":"FAILED"}');
    const fixture = TestBed.createComponent(InvitationNotice);
    fixture.detectChanges();
    const page = fixture.nativeElement as HTMLElement;
    page.querySelector('button')!.click();
    const call = http.expectOne('/api/me/invitation');
    expect(call.request.body).toEqual({ token: 'the-token', session: 'zumba' });
    call.flush({ invitation: 'GIVEN' });
    await settle();
    fixture.detectChanges();
    expect(page.textContent).toContain('Your free session is ready');
    page.querySelector('button')!.click();
    expect(kept()).toBeNull();
  });
});
