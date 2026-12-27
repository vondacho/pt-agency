import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';

import { setLang } from '../i18n/i18n';
import { ptaRequestHeader } from '../api';
import { InvitationsPage } from './invitations-page';

const settle = async () => { for (let i = 0; i < 5; i++) await new Promise(r => setTimeout(r)); };

describe('InvitationsPage', () => {
  let http: HttpTestingController;
  const settings = { sessions: ['zumba'], clientsMayInvite: true, perClientPerYear: 3, perCoachPerYear: 4, perStaffPerYear: 6, obstacle: null };
  const base = { inviter: 'Dana', inviterKind: 'STAFF', language: 'de', sentAt: '2026-12-01T10:00:00Z', expiresAt: '2026-12-31T10:00:00Z', customer: null, session: null };
  const sent = [
    { ...base, id: 'i1', address: 'guest@example.test', state: 'SENT' },
    { ...base, id: 'i2', address: null, state: 'USED', customer: { id: 'c9', name: 'Gina Guest' }, session: 'Zumba' },
    { ...base, id: 'i3', address: null, state: 'EXPIRED' }];

  beforeEach(() => {
    sessionStorage.clear();
    TestBed.configureTestingModule({
      providers: [provideRouter([]), provideHttpClient(withInterceptors([ptaRequestHeader])), provideHttpClientTesting()],
    });
    http = TestBed.inject(HttpTestingController);
  });
  afterEach(() => http.verify());

  async function render(owner: boolean, s: object = settings, left?: number) {
    const fixture = TestBed.createComponent(InvitationsPage);
    fixture.detectChanges();
    http.expectOne('/api/me').flush({ name: 'x', staff: true, owner });
    http.expectOne('/api/invitation-settings').flush(s);
    http.expectOne('/api/invitations').flush(sent);
    await settle();
    fixture.detectChanges();
    if (!owner) http.expectOne('/api/invitations/left').flush({ left });
    if (owner) http.expectOne(r => r.url === '/api/articles').flush([{ id: 'zumba', name: 'Zumba', onSale: true }, { id: 'yoga', name: 'Yoga', onSale: true }, { id: 'old', name: 'Old', onSale: false }]);
    await settle();
    fixture.detectChanges();
    return { fixture, page: fixture.nativeElement as HTMLElement };
  }
  const button = (root: Element, text: string) => [...root.querySelectorAll('button')].find(b => b.textContent?.trim() === text);

  it('sends an invitation and lists it', async () => {
    const { fixture, page } = await render(false);
    expect(page.querySelector('[data-settings]')).toBeNull();
    const address = page.querySelector<HTMLInputElement>('[name=address]')!;
    expect(button(page, 'Send the invitation')!.disabled).toBe(true);
    address.value = 'new@example.test';
    address.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    page.querySelector('form')!.dispatchEvent(new Event('submit'));
    const call = http.expectOne(r => r.method === 'POST');
    expect(call.request.body).toEqual({ address: 'new@example.test', language: 'en' });
    call.flush({ id: 'i4', address: 'new@example.test', expiresAt: '2027-01-26T10:00:00Z' });
    await settle();
    fixture.detectChanges();
    http.expectOne('/api/invitations').flush(sent);
    http.expectOne('/api/invitations/left').flush({ left: 1 });
    await settle();
    fixture.detectChanges();
    expect(page.querySelector('[data-invite]')?.textContent).toContain('You can invite 1 more person this year.');
    expect(page.querySelector('[role=status]')?.textContent).toBe('Invitation sent to new@example.test.');
  });

  it('writes in the language picked, the site’s at first', async () => {
    const { fixture, page } = await render(false);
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

  it('sends again in the same language, only while the address is known', async () => {
    const { fixture, page } = await render(false);
    const row = (id: string) => page.querySelector(`[data-invitation=${id}]`)!;
    expect(row('i2').querySelector('a')?.getAttribute('href')).toBe('/customers/c9');
    expect(row('i3').textContent).toContain('Address deleted');
    expect([row('i2'), row('i3')].flatMap(r => [...r.querySelectorAll('button')])).toEqual([]);
    button(row('i1'), 'Send again')!.click();
    const call = http.expectOne(r => r.method === 'POST');
    expect(call.request.body).toEqual({ address: 'guest@example.test', language: 'de' });
    call.flush({ detail: 'No invitation left: 50 a day.' }, { status: 429, statusText: 'Too Many Requests' });
    await settle();
    fixture.detectChanges();
    expect(page.querySelector('[role=alert]')?.textContent).toBe('No invitation left: 50 a day.');
  });

  it('lets the owner choose the sessions first, keeping the other settings', async () => {
    const { page } = await render(true, { ...settings, sessions: [], obstacle: 'NO_SESSION' });
    expect(page.querySelector('[data-invite]')).toBeNull();
    const boxes = [...page.querySelectorAll<HTMLInputElement>('[data-settings] input[type=checkbox]')];
    expect(boxes.map(b => b.parentElement?.textContent?.trim())).toEqual(['Zumba', 'Yoga', 'Clients may invite too']);
    boxes[1].checked = true;
    boxes[1].dispatchEvent(new Event('change'));
    page.querySelector('[data-settings] form')!.dispatchEvent(new Event('submit'));
    const call = http.expectOne(r => r.method === 'PUT');
    expect(call.request.body).toEqual({ sessions: ['yoga'], clientsMayInvite: true, perClientPerYear: 3, perCoachPerYear: 4, perStaffPerYear: 6 });
    call.flush({ ...settings, sessions: ['yoga'] });
  });

  it('lets the owner open invitations to clients, so many a year', async () => {
    const { fixture, page } = await render(true, { ...settings, clientsMayInvite: false, perClientPerYear: 5 });
    const limit = () => page.querySelector<HTMLInputElement>('[name=perClientPerYear]');
    expect(limit()).toBeNull();
    const open = page.querySelector<HTMLInputElement>('[name=clientsMayInvite]')!;
    open.checked = true;
    open.dispatchEvent(new Event('change'));
    fixture.detectChanges();
    expect(limit()!.value).toBe('5');
    limit()!.value = '2';
    limit()!.dispatchEvent(new Event('input'));
    const coaches = page.querySelector<HTMLInputElement>('[name=perCoachPerYear]')!;
    coaches.value = '1';
    coaches.dispatchEvent(new Event('input'));
    page.querySelector('[data-settings] form')!.dispatchEvent(new Event('submit'));
    const call = http.expectOne(r => r.method === 'PUT');
    expect(call.request.body).toEqual({ sessions: ['zumba'], clientsMayInvite: true, perClientPerYear: 2, perCoachPerYear: 1, perStaffPerYear: 6 });
    call.flush({ ...settings, perClientPerYear: 2 });
  });

  it('tells the staff when they have invited as many as they may', async () => {
    const { page } = await render(false, settings, 0);
    expect(page.querySelector('[data-invite] form')).toBeNull();
    expect(page.querySelector('[data-invite]')?.textContent).toContain('You have no invitation left this year.');
    expect(button(page.querySelector('[data-invitation=i1]')!, 'Send again')).toBeTruthy();
  });

  it('tells the staff why nobody can invite', async () => {
    const { page } = await render(false, { ...settings, sessions: [], obstacle: 'NO_SESSION' });
    expect(page.querySelector('.message')?.textContent).toContain('the owner first chooses');
  });
});
