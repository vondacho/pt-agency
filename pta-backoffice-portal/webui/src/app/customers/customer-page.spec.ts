import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';

import { ptaRequestHeader } from '../api';
import { CustomerPage } from './customer-page';

const settle = async () => { for (let i = 0; i < 5; i++) await new Promise(r => setTimeout(r)); };

describe('CustomerPage', () => {
  let http: HttpTestingController;
  const alice = { id: 'c1', firstName: 'Alice', lastName: 'Martin', requests: [], subscriptions: [
    { id: 's1', articleId: 'card', articleName: '10-session card', from: '2026-12-01', to: '2027-11-30', quotaMax: 10, credits: 7, active: true },
    { id: 's2', articleId: 'all', articleName: 'Unlimited pass', from: '2026-11-01', to: '2027-10-31', credits: 0, active: true }] };

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideRouter([]), provideHttpClient(withInterceptors([ptaRequestHeader])), provideHttpClientTesting()],
    });
    http = TestBed.inject(HttpTestingController);
  });
  afterEach(() => http.verify());

  async function render(owner: boolean, client: object = alice) {
    const fixture = TestBed.createComponent(CustomerPage);
    fixture.componentRef.setInput('id', 'c1');
    fixture.detectChanges();
    http.expectOne('/api/me').flush({ name: 'x', staff: true, owner });
    http.expectOne('/api/customers/c1').flush(client);
    await settle();
    fixture.detectChanges();
    return { fixture, page: fixture.nativeElement as HTMLElement };
  }
  const button = (page: HTMLElement, text: string) => [...page.querySelectorAll('button')].find(b => b.textContent?.trim() === text);

  it('counts the sessions used, not those left', async () => {
    const { page } = await render(false);
    expect([...page.querySelectorAll('td.num')].map(td => td.textContent?.trim())).toEqual(['3 / 10', '–']);
  });

  it('closes the account once the owner has read what it changes', async () => {
    const { fixture, page } = await render(true);
    const show = async () => { await settle(); fixture.detectChanges(); };
    button(page, 'Close the account…')!.click();
    // the planning does not say
    http.expectOne('/api/customers/c1/closure').flush({ subscriptions: 1, keptUntil: '2028-12-30' });
    await show();
    expect(page.querySelector('[data-account]')!.textContent).toContain('cannot be read for now');
    button(page, 'Yes, close the account')!.click();
    http.expectOne({ method: 'POST', url: '/api/customers/c1/closure' }).flush({ subscriptions: 1, keptUntil: '2028-12-30' });
    await show();
    http.expectOne('/api/customers/c1').flush({ ...alice, closed: { by: 'OWNER', at: '2026-12-30T10:00:00Z' } });
    await show();
    expect(button(page, 'Offer a free session')).toBeUndefined();
    expect(button(page, 'Open the account again')).toBeDefined();
  });

  it('erases who a former client was once the owner has read what goes and what stays', async () => {
    const { fixture, page } = await render(true, { ...alice, closed: { by: 'CLIENT', at: '2026-12-30T10:00:00Z' } });
    const show = async () => { await settle(); fixture.detectChanges(); };
    button(page, 'Erase who they were…')!.click();
    http.expectOne({ method: 'GET', url: '/api/customers/c1/erasure' }).flush({ toCollect: [] });
    await show();
    const said = page.querySelector('[data-account]')!.textContent!;
    expect(said).toContain('There is no way back.');
    expect(said).not.toContain('not collected yet');
    button(page, 'Yes, erase for good')!.click();
    http.expectOne({ method: 'POST', url: '/api/customers/c1/erasure' }).flush(null);
    await show();
    http.expectOne('/api/customers/c1').flush({ ...alice, firstName: undefined, lastName: undefined, former: true, closed: { by: 'CLIENT', at: '2026-12-30T10:00:00Z' } });
    await show();
    expect(page.textContent).toContain('Who they were is erased.');
    expect(button(page, 'Yes, erase for good')).toBeUndefined();
  });

  it('shows what a forgotten client bought, and nothing to open again', async () => {
    const { page } = await render(true, { ...alice, firstName: undefined, lastName: undefined, former: true, closed: { by: 'CLIENT', at: '2024-06-30T10:00:00Z' } });
    expect(page.querySelector('h1')!.textContent!.trim()).toBe('Former client');
    expect(page.querySelectorAll('td.num')).toHaveLength(2);
    expect(page.textContent).toContain('erased for good');
    expect(button(page, 'Open the account again')).toBeUndefined();
    expect(page.textContent).not.toContain('undefined');
  });

  it('offers a free session to the owner only', async () => {
    const { page } = await render(false);
    expect(button(page, 'Offer a free session')).toBeUndefined();
  });

  it('gives one session among those on sale, then shows it', async () => {
    const { fixture, page } = await render(true);
    button(page, 'Offer a free session')!.click();
    http.expectOne(r => r.url === '/api/articles' && r.params.get('tag') === 'SESSION').flush([
      { id: 'zumba', name: 'Zumba', onSale: true }, { id: 'old', name: 'Old class', onSale: false }]);
    await settle();
    fixture.detectChanges();
    const select = page.querySelector('select')!;
    expect([...select.options].map(o => o.textContent)).toEqual(['Choose a session', 'Zumba']);
    expect(button(page, 'Offer')!.disabled).toBe(true);
    select.value = 'zumba';
    select.dispatchEvent(new Event('change'));
    fixture.detectChanges();
    button(page, 'Offer')!.click();
    const given = http.expectOne('/api/customers/c1/free-passes');
    expect(given.request.body).toEqual({ articleId: 'zumba' });
    expect(given.request.headers.get('X-PTA-Request')).toBe('1');
    given.flush({ id: 's3', to: '2027-01-26' });
    await settle();
    fixture.detectChanges();
    http.expectOne('/api/customers/c1').flush({ ...alice, subscriptions: [
      { id: 's3', articleId: 'zumba', articleName: 'Zumba', from: '2026-12-27', to: '2027-01-26', quotaMax: 1, credits: 1, active: true, offered: true, reserved: true }] });
    await settle();
    fixture.detectChanges();
    expect(page.querySelector('[role=status]')?.textContent).toContain('Free session of Zumba offered, valid until');
    expect(page.querySelector('tbody td')?.textContent?.replace(/\s+/g, ' ').trim()).toBe('Zumba Free');
    expect(page.querySelector('td.num')?.textContent?.replace(/\s+/g, ' ').trim()).toBe('0 / 1 1 reserved');
  });
});
