import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { ActivatedRoute, convertToParamMap } from '@angular/router';

import { AuthService } from '../auth/auth.service';
import { PaymentStatus } from './payments.service';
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

  async function render(status: PaymentStatus) {
    const fixture = TestBed.createComponent(PaymentsPage);
    const go = vi.spyOn(fixture.componentInstance as unknown as { go: (url: string) => void }, 'go').mockImplementation(() => {});
    fixture.detectChanges();
    http.expectOne('/api/payments').flush(status);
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
    const { page } = await render(none);
    expect(page.querySelector('button')).toBeNull();
    expect(page.textContent).toContain('Only the business\'s owner');
  });
});
