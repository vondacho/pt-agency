import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { ActivatedRoute, convertToParamMap } from '@angular/router';

import { AuthService } from '../auth/auth.service';
import { Payment, PaymentStatus } from './payments.service';
import { PaymentsPage } from './payments-page';

describe('PaymentsPage', () => {
  let http: HttpTestingController;

  const none: PaymentStatus = { mode: 'NONE', chargesEnabled: false, detailsSubmitted: false, payoutsEnabled: false, currency: 'chf' };

  function setUp(query: Record<string, string> = {}, owner = true) {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting(),
        { provide: AuthService, useValue: { owner: signal(owner) } },
        { provide: ActivatedRoute, useValue: { snapshot: { queryParamMap: convertToParamMap(query) } } }],
    });
    http = TestBed.inject(HttpTestingController);
  }

  async function render(status: PaymentStatus, received: Payment[] | null = [], owner = true) {
    const fixture = TestBed.createComponent(PaymentsPage);
    const go = vi.spyOn(fixture.componentInstance as unknown as { go: (url: string) => void }, 'go').mockImplementation(() => {});
    fixture.detectChanges();
    http.expectOne('/api/payments').flush(status);
    if (!owner) http.expectNone('/api/payments/received');
    else if (received) http.expectOne('/api/payments/received').flush(received);
    else http.expectOne('/api/payments/received').flush({ detail: 'The payments are temporarily unavailable.' }, { status: 502, statusText: 'Bad Gateway' });
    await fixture.whenStable();
    fixture.detectChanges();
    return { page: fixture.nativeElement as HTMLElement, fixture, go };
  }

  it('sets up the business\'s Stripe account in its country, on Stripe\'s pages', async () => {
    setUp();
    const { page, fixture, go } = await render(none);
    expect(page.textContent).toContain('Online payments are off');
    const select = page.querySelector('select') as HTMLSelectElement;
    select.value = 'PT';
    select.dispatchEvent(new Event('change'));
    [...page.querySelectorAll('button')].find(b => b.textContent?.includes('Set up online payments'))!.click();
    const post = http.expectOne('/api/payments/onboarding');
    expect(post.request.body).toEqual({ country: 'PT' });
    post.flush({ url: 'https://connect.stripe.test/setup/s/x' });
    await fixture.whenStable();
    expect(go).toHaveBeenCalledWith('https://connect.stripe.test/setup/s/x');
  });

  it('tells, back from Stripe, that it checks the details', async () => {
    setUp({ from: 'stripe' });
    const { page } = await render({ ...none, account: 'acct_1', detailsSubmitted: true });
    expect(page.textContent).toContain('Stripe is checking the details');
    expect([...page.querySelectorAll('button')].map(b => b.textContent)).toEqual(['Continue on Stripe']);
  });

  it('shows online payments on, on the business\'s account', async () => {
    setUp();
    const { page } = await render({ mode: 'CONNECTED', account: 'acct_1', chargesEnabled: true, detailsSubmitted: true,
      payoutsEnabled: true, currency: 'eur' });
    expect(page.querySelector('[role="status"]')?.textContent).toContain('acct_1');
    expect(page.querySelector('[role="status"]')?.textContent).toContain('EUR');
    expect(page.querySelector('button')).toBeNull();
  });

  it('says a demo business takes no online payment, with nothing to set up', async () => {
    setUp();
    const { page } = await render({ mode: 'NONE', chargesEnabled: false, detailsSubmitted: false, payoutsEnabled: false,
      currency: 'chf', demo: true });
    expect(page.querySelector('[role="status"]')?.textContent).toContain('demo business');
    expect(page.querySelector('button')).toBeNull();
    expect(page.querySelector('select')).toBeNull();
  });

  it('says why it could not go to Stripe', async () => {
    setUp();
    const { page, fixture } = await render(none);
    [...page.querySelectorAll('button')].find(b => b.textContent?.includes('Set up'))!.click();
    http.expectOne('/api/payments/onboarding')
      .flush({ detail: 'Payments are temporarily unavailable.' }, { status: 502, statusText: 'Bad Gateway' });
    await fixture.whenStable();
    fixture.detectChanges();
    expect(page.querySelector('[role="alert"]')?.textContent).toContain('temporarily unavailable');
  });
  it('leaves the setting up to the business\'s owner', async () => {
    setUp({}, false);
    const { page } = await render(none, [], false);
    expect(page.querySelector('button')).toBeNull();
    expect(page.querySelector('[data-payments]')).toBeNull();
    expect(page.textContent).toContain('Only the business\'s owner');
  });

  const payment = (n: number, more: Partial<Payment> = {}): Payment => ({ id: `p${n}`, paidAt: `2026-12-0${n % 9 + 1}T09:30:00Z`, customerId: null,
    payer: 'Lucia Núñez', team: false, articleName: `Article ${n}`, amount: 2400, currency: 'chf', state: 'PAID', refundedAt: null, ...more });
  const cells = (page: HTMLElement, column: number) =>
    [...page.querySelectorAll(`[data-payments] tbody td:nth-child(${column})`)].map(c => c.textContent!.trim());

  it('lists what was paid, sorted as asked', async () => {
    setUp();
    const { page, fixture } = await render(none, [payment(3), payment(2, { amount: 100 }), payment(1, { team: true, payer: null })]);
    expect(cells(page, 3)).toEqual(['Article 3', 'Article 2', 'Article 1']);
    expect(cells(page, 2)).toEqual(['Lucia Núñez', 'Lucia Núñez', 'A member of the team']);
    page.querySelectorAll<HTMLElement>('[data-payments] th button')[3].click();
    fixture.detectChanges();
    expect(cells(page, 3)[0]).toBe('Article 2');
    expect(page.textContent).not.toContain('latest payments');
    sessionStorage.clear();
  });

  it('says that only the latest are shown when there may be more', async () => {
    setUp();
    const { page } = await render(none, Array.from({ length: 200 }, (_, n) => payment(n)));
    expect(page.textContent).toContain('Only the 200 latest payments are shown.');
  });

  it('tells that the payments cannot be read, not that there are none', async () => {
    setUp();
    const { page, fixture } = await render(none, null);
    await fixture.whenStable();
    fixture.detectChanges();
    expect(page.querySelector('[data-payments] [role="alert"]')?.textContent).toContain('temporarily unavailable');
    expect(page.textContent).not.toContain('No payment was made');
  });
});
