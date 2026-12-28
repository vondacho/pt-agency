import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';

import { ptaRequestHeader } from '../sessions/booking-actions.service';
import { Me } from '../sessions/session.model';
import { CompleteProfilePage } from './complete-profile-page';

/** A few turns of the event loop: the page's promises go on. */
const settle = async () => { for (let i = 0; i < 5; i++) await new Promise(r => setTimeout(r)); };

describe('CompleteProfilePage', () => {
  let http: HttpTestingController;

  beforeEach(() => {
    localStorage.removeItem('pta-theme');
    localStorage.removeItem('pta-invitation');
    localStorage.removeItem('pta-gift');
    TestBed.configureTestingModule({
      providers: [provideRouter([]), provideHttpClient(withInterceptors([ptaRequestHeader])), provideHttpClientTesting()],
    });
    http = TestBed.inject(HttpTestingController);
  });

  async function render(me: Me) {
    const fixture = TestBed.createComponent(CompleteProfilePage);
    fixture.detectChanges();
    http.expectOne('/api/me').flush(me);
    await fixture.whenStable();
    fixture.detectChanges();
    return fixture;
  }

  function set(page: HTMLElement, name: string, value: string) {
    const field = page.querySelector<HTMLInputElement | HTMLSelectElement>(`[formcontrolname=${name}]`)!;
    field.value = value;
    field.dispatchEvent(new Event(field.tagName === 'SELECT' ? 'change' : 'input'));
  }

  it('saves the profile, ends the session and signs in again', async () => {
    const fixture = await render({ authenticated: true, name: 'Erin', linked: false });
    const page = fixture.nativeElement as HTMLElement;
    const navigate = vi.spyOn(fixture.componentInstance as unknown as { navigate: (url: string) => void }, 'navigate')
      .mockImplementation(() => {});
    set(page, 'birth', '1992-03-04');
    set(page, 'gender', 'FEMALE');
    set(page, 'zip', '1003');
    set(page, 'city', 'Lausanne');
    page.querySelector<HTMLFormElement>('form')!.dispatchEvent(new Event('submit'));

    const signUp = http.expectOne('/api/me/participant');
    expect(signUp.request.headers.get('X-PTA-Request')).toBe('1');
    expect(signUp.request.body).toEqual({
      salutation: null, birth: '1992-03-04', gender: 'FEMALE', phone: null,
      delivery: { streetNo: null, zip: '1003', city: 'Lausanne', country: 'CH' },
    });
    signUp.flush({ participant: 'p1', known: false }, { status: 201, statusText: 'Created' });
    await settle();
    http.expectOne('/api/me/session/refresh').flush(null, { status: 204, statusText: 'No Content' });
    await settle();
    expect(navigate).toHaveBeenCalledWith(expect.stringMatching(/^\/login\?pta_mode=(light|dark)&ui_locales=en$/));
  });

  it('asks for the missing details before sending anything', async () => {
    const fixture = await render({ authenticated: true, name: 'Erin', linked: false });
    const page = fixture.nativeElement as HTMLElement;
    page.querySelector<HTMLFormElement>('form')!.dispatchEvent(new Event('submit'));
    fixture.detectChanges();
    http.expectNone('/api/me/participant');
    expect(page.querySelector('[role=alert]')?.textContent).toContain('birth date');
  });

  it('shows why the agency refused', async () => {
    const fixture = await render({ authenticated: true, name: 'Erin', linked: false });
    const page = fixture.nativeElement as HTMLElement;
    set(page, 'birth', '1992-03-04');
    set(page, 'gender', 'FEMALE');
    set(page, 'zip', '1003');
    set(page, 'city', 'Lausanne');
    page.querySelector<HTMLFormElement>('form')!.dispatchEvent(new Event('submit'));
    http.expectOne('/api/me/participant').flush(
      { code: 'EmailNotConfirmed', detail: 'x' }, { status: 403, statusText: 'Forbidden' });
    await settle();
    fixture.detectChanges();
    expect(page.querySelector('[role=alert]')?.textContent).toContain('confirm your e-mail');
  });

  it('tells a complete profile there is nothing to do', async () => {
    const page = (await render({ authenticated: true, name: 'Alice', linked: true })).nativeElement as HTMLElement;
    expect(page.querySelector('form')).toBeNull();
    expect(page.textContent).toContain('Your profile is complete');
  });

  it('sends the gift they came with, and keeps what became of it', async () => {
    localStorage.setItem('pta-gift', '{"token":"the-gift"}');
    const fixture = await render({ authenticated: true, name: 'Erin', linked: false });
    const page = fixture.nativeElement as HTMLElement;
    vi.spyOn(fixture.componentInstance as unknown as { navigate: (url: string) => void }, 'navigate').mockImplementation(() => {});
    expect(page.querySelector('[data-gift]')?.textContent).toContain('Your gift will be added');
    for (const [name, value] of [['birth', '1992-03-04'], ['gender', 'FEMALE'], ['zip', '1003'], ['city', 'Lausanne']]) set(page, name, value);
    page.querySelector<HTMLFormElement>('form')!.dispatchEvent(new Event('submit'));
    const signUp = http.expectOne('/api/me/participant');
    expect(signUp.request.body.gift).toBe('the-gift');
    expect(signUp.request.body.invitation).toBeUndefined();
    signUp.flush({ participant: 'p1', known: false, gift: 'FAILED' });
    await settle();
    expect(localStorage.getItem('pta-gift')).toBe('{"token":"the-gift","outcome":"FAILED"}');
    http.expectOne('/api/me/session/refresh').flush(null);
  });

  it('has who was invited choose their free session, and sends it with the profile', async () => {
    localStorage.setItem('pta-invitation', '{"token":"the-token"}');
    const fixture = await render({ authenticated: true, name: 'Erin', linked: false });
    const page = fixture.nativeElement as HTMLElement;
    vi.spyOn(fixture.componentInstance as unknown as { navigate: (url: string) => void }, 'navigate').mockImplementation(() => {});
    http.expectOne('/api/invitations/lookup').flush({ state: 'SENT', inviter: 'Lia', sessions: [{ id: 'yoga', name: 'Yoga' }, { id: 'zumba', name: 'Zumba' }] });
    await settle();
    fixture.detectChanges();
    set(page, 'birth', '1992-03-04');
    set(page, 'gender', 'FEMALE');
    set(page, 'zip', '1003');
    set(page, 'city', 'Lausanne');
    const submit = () => { page.querySelector<HTMLFormElement>('form')!.dispatchEvent(new Event('submit')); fixture.detectChanges(); };
    submit();
    http.expectNone('/api/me/participant');
    expect(page.querySelector('footer [role=alert]')?.textContent).toBe('Please choose your free session.');
    page.querySelector<HTMLInputElement>('input[value=zumba]')!.dispatchEvent(new Event('change'));
    submit();
    const signUp = http.expectOne('/api/me/participant');
    expect(signUp.request.body.invitation).toEqual({ token: 'the-token', session: 'zumba' });
    signUp.flush({ participant: 'p1', known: false, invitation: 'GIVEN' });
    await settle();
    expect(localStorage.getItem('pta-invitation')).toBe('{"outcome":"GIVEN"}');
    http.expectOne('/api/me/session/refresh').flush(null);
  });

  it('does not lose the free session while the invitation cannot be read', async () => {
    localStorage.setItem('pta-invitation', '{"token":"the-token"}');
    const fixture = await render({ authenticated: true, name: 'Erin', linked: false });
    const page = fixture.nativeElement as HTMLElement;
    http.expectOne('/api/invitations/lookup').flush(null, { status: 502, statusText: 'Bad Gateway' });
    await settle();
    fixture.detectChanges();
    page.querySelector<HTMLButtonElement>('button.link')!.click();
    http.expectOne('/api/invitations/lookup').flush({ state: 'EXPIRED', inviter: 'Lia', sessions: [] });
    await settle();
    fixture.detectChanges();
    expect(page.textContent).toContain('no longer open. You can register all the same.');
    expect(localStorage.getItem('pta-invitation')).toBeNull();
  });

  it('registers without a free session when none is left to choose', async () => {
    localStorage.setItem('pta-invitation', '{"token":"the-token"}');
    const fixture = await render({ authenticated: true, name: 'Erin', linked: false });
    const page = fixture.nativeElement as HTMLElement;
    vi.spyOn(fixture.componentInstance as unknown as { navigate: (url: string) => void }, 'navigate').mockImplementation(() => {});
    http.expectOne('/api/invitations/lookup').flush({ state: 'SENT', inviter: 'Lia', sessions: [] });
    await settle();
    fixture.detectChanges();
    expect(page.textContent).toContain('ask us for your free session');
    expect(page.querySelector('[role=radiogroup]')).toBeNull();
    for (const [name, value] of [['birth', '1992-03-04'], ['gender', 'FEMALE'], ['zip', '1003'], ['city', 'Lausanne']]) set(page, name, value);
    page.querySelector<HTMLFormElement>('form')!.dispatchEvent(new Event('submit'));
    const signUp = http.expectOne('/api/me/participant');
    expect(signUp.request.body.invitation).toBeUndefined();
    signUp.flush({ participant: 'p1', known: false });
    await settle();
    expect(localStorage.getItem('pta-invitation')).toBeNull();
    http.expectOne('/api/me/session/refresh').flush(null);
  });
});
