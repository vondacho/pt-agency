import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';

import { setLang } from '../i18n/i18n';
import { ptaRequestHeader } from '../api';
import { InvitationsPage } from './invitations-page';

const settle = async () => { for (let i = 0; i < 5; i++) await new Promise(r => setTimeout(r)); };

describe('InvitationsPage', () => {
  let http: HttpTestingController;
  const base = { language: 'de', sentAt: '2026-12-01T10:00:00Z', expiresAt: '2026-12-31T10:00:00Z' };
  const sent = [
    { ...base, id: 'i1', address: 'guest@example.test', state: 'SENT' },
    { ...base, id: 'i2', state: 'USED', customer: 'Gina Guest' },
    { ...base, id: 'i3', state: 'EXPIRED' }];

  beforeEach(() => {
    sessionStorage.clear();
    TestBed.configureTestingModule({ providers: [provideHttpClient(withInterceptors([ptaRequestHeader])), provideHttpClientTesting()] });
    http = TestBed.inject(HttpTestingController);
  });
  afterEach(() => http.verify());

  async function render(mine: object) {
    const fixture = TestBed.createComponent(InvitationsPage);
    fixture.detectChanges();
    http.expectOne('/api/invitations').flush(mine);
    await settle();
    fixture.detectChanges();
    return { fixture, page: fixture.nativeElement as HTMLElement };
  }
  const button = (root: Element, text: string) => [...root.querySelectorAll('button')].find(b => b.textContent?.trim() === text)!;

  it('sends an invitation, and again in the same language', async () => {
    const { fixture, page } = await render({ sent });
    const address = page.querySelector<HTMLInputElement>('[name=address]')!;
    address.value = 'new@example.test';
    address.dispatchEvent(new Event('input'));
    page.querySelector('form')!.dispatchEvent(new Event('submit'));
    const call = http.expectOne(r => r.method === 'POST');
    expect(call.request.body).toEqual({ address: 'new@example.test', language: 'en' });
    call.flush({ address: 'new@example.test' });
    await settle();
    fixture.detectChanges();
    http.expectOne('/api/invitations').flush({ sent });
    await settle();
    fixture.detectChanges();
    expect(page.querySelector('[role=status]')?.textContent).toBe('Invitation sent to new@example.test.');

    button(page.querySelector('[data-invitation=i1]')!, 'Send again').click();
    const again = http.expectOne(r => r.method === 'POST');
    expect(again.request.body).toEqual({ address: 'guest@example.test', language: 'de' });
    again.flush({ detail: 'No invitation left: 50 a day.' }, { status: 429, statusText: 'Too Many Requests' });
    await settle();
    fixture.detectChanges();
    expect(page.querySelector('[role=alert]')?.textContent).toBe('No invitation left: 50 a day.');
  });

  it('writes in the language picked, the site’s at first', async () => {
    const { fixture, page } = await render({ sent });
    const select = page.querySelector<HTMLSelectElement>('[name=language]')!;
    expect(select.value).toBe('en');
    setLang('fr');
    fixture.detectChanges();
    expect(select.value).toBe('fr');
    select.value = 'de';
    select.dispatchEvent(new Event('change'));
    const address = page.querySelector<HTMLInputElement>('[name=address]')!;
    address.value = 'new@example.test';
    address.dispatchEvent(new Event('input'));
    page.querySelector('form')!.dispatchEvent(new Event('submit'));
    const call = http.expectOne(r => r.method === 'POST');
    expect(call.request.body).toEqual({ address: 'new@example.test', language: 'de' });
    call.flush({ detail: 'x' }, { status: 409, statusText: 'Conflict' });
    await settle();
    setLang('en');
    localStorage.removeItem('pta-lang');
  });

  it('tells what became of each, and cancels an open one', async () => {
    const { fixture, page } = await render({ sent });
    expect(page.querySelector('[data-invitation=i2]')?.textContent).toContain('Gina Guest');
    expect(page.querySelector('[data-invitation=i3]')?.textContent).toContain('Address deleted');
    expect(page.querySelectorAll('tbody button')).toHaveLength(2);
    button(page.querySelector('[data-invitation=i1]')!, 'Cancel').click();
    http.expectOne(r => r.method === 'DELETE' && r.url === '/api/invitations/i1').flush(null);
    await settle();
    fixture.detectChanges();
    http.expectOne('/api/invitations').flush({ sent: [] });
    await settle();
    fixture.detectChanges();
    expect(page.querySelector('.empty')?.textContent).toBe('No invitation yet.');
  });

  it('says how many more people the coach may invite', async () => {
    expect((await render({ left: 3, sent })).page.textContent).toContain('You can invite 3 more people this year.');
    const { page } = await render({ left: 0, sent });
    expect(page.querySelector('form')).toBeNull();
    expect(button(page.querySelector('[data-invitation=i1]')!, 'Send again')).toBeTruthy();
  });

  it('says why nobody can invite', async () => {
    const { page } = await render({ obstacle: 'NO_SESSION', sent: [] });
    expect(page.querySelector('[data-invite]')).toBeNull();
    expect(page.querySelector('.message')?.textContent).toContain('the owner first chooses');
  });
});
