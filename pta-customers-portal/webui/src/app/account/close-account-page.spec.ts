import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';

import { ptaRequestHeader } from '@pta/webui-kit/api';
import { ClosedAccount } from './closed-account';
import { CloseAccountPage } from './close-account-page';

const settle = () => new Promise((resolve) => setTimeout(resolve));

describe('closing the account', () => {
  let http: HttpTestingController;
  const closure = { closed: false, keptUntil: '2028-12-30', subscriptions: [{ name: 'Card', to: '2027-06-30', sessions: 6 }], invitations: 0 };

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideRouter([]), provideHttpClient(withInterceptors([ptaRequestHeader])), provideHttpClientTesting()],
    });
    http = TestBed.inject(HttpTestingController);
  });

  async function render(page: typeof CloseAccountPage | typeof ClosedAccount, me: object, told: object) {
    const fixture = TestBed.createComponent<unknown>(page);
    const show = async () => { await settle(); TestBed.tick(); fixture.detectChanges(); };
    fixture.detectChanges();
    http.expectOne('/api/me').flush({ authenticated: true, name: 'Alice', ...me });
    await show();
    http.expectOne('/api/me/closure').flush(told);
    await show();
    return { show, element: fixture.nativeElement as HTMLElement };
  }

  it('says that the sessions are cancelled all the same when they cannot be read', async () => {
    const { element } = await render(CloseAccountPage, { linked: true }, closure);
    expect(element.querySelector('[data-lost=sessions]')!.textContent).toContain('cancelled all the same');
    expect(element.querySelector('[data-lost=passes]')!.textContent).toContain('until 30 Jun 2027 · 6 sessions');
    expect(element.textContent).not.toContain('invitation');
  });

  it('says why it could not be closed, and lets try again', async () => {
    const { element, show } = await render(CloseAccountPage, { linked: true }, { ...closure, sessions: [] });
    const confirm = element.querySelector<HTMLButtonElement>('button.is-danger')!;
    confirm.click();
    http.expectOne({ method: 'POST', url: '/api/me/closure' }).flush({ detail: 'Your account is temporarily unavailable.' }, { status: 502, statusText: 'Bad Gateway' });
    await show();
    expect(element.querySelector('[role=alert]')).toBeTruthy();
    expect(confirm.disabled).toBe(false);
  });

  it('is opened again by the client, unless the business closed it', async () => {
    const mine = await render(ClosedAccount, { linked: false, closed: 'CLIENT' }, { ...closure, closed: true });
    expect(mine.element.textContent).toContain('30 Dec 2028');
    mine.element.querySelector('button')!.click();
    const opened = http.expectOne({ method: 'DELETE', url: '/api/me/closure' });
    expect(opened.request.headers.get('X-PTA-Request')).toBe('1');
    opened.flush(null);
    await mine.show();
    http.expectOne('/api/me');
  });

  it('is only the business’s to open when it closed it', async () => {
    const { element } = await render(ClosedAccount, { linked: false, closed: 'OWNER' }, { ...closure, closed: true });
    // their data are theirs all the same
    expect([...element.querySelectorAll('button')].map((b) => b.textContent!.trim())).toEqual(['Download my data']);
    expect(element.querySelector('a')!.getAttribute('href')).toBe('/contact');
  });
});
