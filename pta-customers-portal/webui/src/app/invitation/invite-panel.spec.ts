import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';

import { setLang } from '../i18n/i18n';
import { ptaRequestHeader } from '../sessions/booking-actions.service';
import { InvitePanel, MyInvitations } from './invite-panel';

const settle = async () => { for (let i = 0; i < 5; i++) await new Promise(r => setTimeout(r)); };

describe('InvitePanel', () => {
  let http: HttpTestingController;
  const sent: MyInvitations['sent'] = [
    { id: 'i1', address: 'friend@example.test', state: 'SENT', sentAt: '2026-12-01T10:00:00Z', expiresAt: '2026-12-31T10:00:00Z' },
    { id: 'i2', state: 'USED', sentAt: '2026-11-01T10:00:00Z', expiresAt: '2026-12-01T10:00:00Z' }];

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(withInterceptors([ptaRequestHeader])), provideHttpClientTesting()] });
    http = TestBed.inject(HttpTestingController);
  });
  afterEach(() => http.verify());

  async function render(mine: MyInvitations) {
    const fixture = TestBed.createComponent(InvitePanel);
    const update = async (m: MyInvitations) => {
      fixture.detectChanges();
      http.expectOne('/api/me/invitations').flush(m);
      await settle();
      fixture.detectChanges();
    };
    await update(mine);
    return { fixture, update, page: fixture.nativeElement as HTMLElement };
  }

  it('is not there where clients do not invite', async () => {
    expect((await render({ open: false, left: 0, sent: [] })).page.textContent?.trim()).toBe('');
  });

  it('keeps what was sent before clients could no longer invite', async () => {
    const { page } = await render({ open: false, left: 0, sent });
    expect(page.querySelector('form')).toBeNull();
    expect(page.textContent).toContain('Invitations are closed for now.');
    expect(page.querySelectorAll('li')).toHaveLength(2);
  });

  it('sends one, then tells how many are left', async () => {
    const { fixture, update, page } = await render({ open: true, left: 2, sent: [] });
    expect(page.textContent).toContain('You can still send 2 invitations this year.');
    const address = page.querySelector<HTMLInputElement>('[name=address]')!;
    address.value = 'friend@example.test';
    address.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    page.querySelector('form')!.dispatchEvent(new Event('submit'));
    const call = http.expectOne(r => r.method === 'POST');
    expect(call.request.body).toEqual({ address: 'friend@example.test', language: 'en' });
    call.flush({ id: 'i1' });
    await settle();
    await update({ open: true, left: 1, sent: [sent[0]] });
    expect(page.querySelector('[role=status]')?.textContent).toBe('Invitation sent to friend@example.test.');
    expect(page.textContent).toContain('You can still send 1 invitation this year.');
    expect(page.querySelector<HTMLInputElement>('[name=address]')!.value).toBe('');
  });

  it('announces the reward, where there is one', async () => {
    expect((await render({ open: true, left: 2, sent: [] })).page.textContent).not.toContain('You get a free session too');
    expect((await render({ open: true, left: 2, rewarded: true, sent: [] })).page.textContent).toContain('You get a free session too');
  });

  it('writes in the language picked, the site’s at first', async () => {
    const { fixture, page } = await render({ open: true, left: 2, sent: [] });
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
    fixture.detectChanges();
    http.expectOne('/api/me/invitations').flush({ open: true, left: 2, sent: [] });
    await settle();
    setLang('en');
    localStorage.removeItem('pta-lang');
  });

  it('says a refusal in the visitor’s words, keeping the address', async () => {
    const { fixture, update, page } = await render({ open: true, left: 2, sent: [] });
    const address = page.querySelector<HTMLInputElement>('[name=address]')!;
    address.value = 'bob@example.ch';
    address.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    page.querySelector('form')!.dispatchEvent(new Event('submit'));
    http.expectOne(r => r.method === 'POST').flush({ code: 'AddressNotInvitable', detail: 'x' }, { status: 409, statusText: 'Conflict' });
    await settle();
    await update({ open: true, left: 2, sent: [] });
    expect(page.querySelector('[role=alert]')?.textContent).toBe('This address can’t be invited.');
    expect(page.querySelector<HTMLInputElement>('[name=address]')!.value).toBe('bob@example.ch');
  });

  it('lists theirs when none is left, and cancels an open one', async () => {
    const { update, page } = await render({ open: true, left: 0, sent });
    expect(page.querySelector('form')).toBeNull();
    expect(page.textContent).toContain('You have no invitation left for now.');
    expect(page.querySelector('[data-invitation=i2]')?.textContent).toContain('Address deleted');
    expect(page.querySelectorAll('li button')).toHaveLength(1);
    page.querySelector<HTMLButtonElement>('li button')!.click();
    http.expectOne(r => r.method === 'DELETE' && r.url === '/api/me/invitations/i1').flush(null);
    await settle();
    await update({ open: true, left: 0, sent });
    expect(page.querySelector('[role=status]')?.textContent).toContain('its link no longer works');
  });
});
