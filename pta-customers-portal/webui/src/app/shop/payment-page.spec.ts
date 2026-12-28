import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';

import { PaymentPage, POLL_EVERY_MS, POLL_TIMES } from './payment-page';
import { MyPayment } from './payment.service';

describe('PaymentPage', () => {
  let http: HttpTestingController;

  const payment = (status: MyPayment['status']): MyPayment => ({
    id: 'o1', articleId: 'monthly', name: 'Monthly group pass', amount: 13900, currency: 'chf', startDate: '2026-11-26',
    status, createdAt: '2026-11-24T10:00:00Z', paidAt: status === 'PENDING' ? undefined : '2026-11-24T10:01:00Z',
  });

  async function settle(f: ComponentFixture<unknown>) {
    await new Promise(resolve => setTimeout(resolve));
    TestBed.tick();
    f.detectChanges();
  }

  async function render(answer: MyPayment | 'error') {
    const fixture = TestBed.createComponent(PaymentPage);
    fixture.componentRef.setInput('order', 'o1');
    fixture.detectChanges();
    const request = http.expectOne('/api/me/payments/o1');
    if (answer === 'error') request.flush({ detail: 'down' }, { status: 502, statusText: 'Bad Gateway' });
    else request.flush(answer);
    await settle(fixture);
    // My space is refreshed once activated
    http.match(r => r.url === '/api/me/subscriptions' || r.url === '/api/me/payments' || r.url === '/api/me').forEach(r => r.flush(
      r.request.url === '/api/me' ? { authenticated: true, linked: true } : r.request.url === '/api/me/payments' ? [] : { subscriptions: [], requests: [] }));
    return { fixture, page: fixture.nativeElement as HTMLElement };
  }

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()] });
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    http.match(() => true).forEach(r => r.flush([]));
    vi.useRealTimers();
  });

  it('thanks the participant once the subscription exists', async () => {
    const { page } = await render(payment('ACTIVATED'));
    expect(page.querySelector('h1')?.textContent).toBe("Thank you, it's paid");
    expect(page.textContent).toContain('Monthly group pass');
    expect(page.textContent).toContain('CHF');
    expect(page.querySelector('a[href="/sessions"]')?.textContent).toContain('Book a session');
  });

  it('says where to collect the product bought', async () => {
    const { page } = await render({ ...payment('ACTIVATED'), name: 'Steel bottle', product: true });
    expect(page.textContent).toContain('Steel bottle is waiting for you at the studio');
    expect(page.querySelector('a[href="/sessions"]')).toBeNull();
  });

  it('says a gift is on its way, or given back', async () => {
    const gift = await render({ ...payment('ACTIVATED'), gift: true });
    expect(gift.page.textContent).toContain('Your gift, Monthly group pass, is on its way');
    expect(gift.page.querySelector('a[href="/sessions"]')).toBeNull();
    const returned = await render({ ...payment('REFUNDED'), gift: true });
    expect(returned.page.textContent).toContain('refunded in full');
    expect(returned.page.querySelector('a[href="/book"]')).toBeNull();
  });

  it('says that what could not be given, or was paid twice, is refunded', async () => {
    const pass = await render(payment('REFUNDED'));
    expect(pass.page.querySelector('h1')?.textContent).toBe('Payment refunded');
    expect(pass.page.textContent).toContain('You already have Monthly group pass');
    expect(pass.page.querySelector('a[href="/book"]')).toBeNull();

    const session = await render({ ...payment('REFUNDED'), appointment: true });
    expect(session.page.textContent).toContain('The slot was taken');
    expect(session.page.querySelector('a[href="/book"]')).not.toBeNull();

    vi.useFakeTimers({ toFake: ['setInterval', 'clearInterval'] });
    const soon = await render({ ...payment('PAID'), digital: true, refunding: true });
    expect(soon.page.querySelector('h1')?.textContent).toBe('Your payment is being refunded');
    vi.advanceTimersByTime(POLL_EVERY_MS); // settled, for the client: not asked again
    TestBed.tick();
    http.expectNone('/api/me/payments/o1');
  });

  it('leads to the programme bought', async () => {
    const { page } = await render({ ...payment('ACTIVATED'), name: 'Programme Dance fit', program: true });
    expect(page.textContent).toContain('Programme Dance fit is yours');
    expect(page.querySelector('a[href="/me/programs"]')?.textContent).toContain('My programme');
    expect(page.querySelector('a[href="/sessions"]')).toBeNull();
  });

  it('says nothing was charged when the payment did not go through', async () => {
    const expired = await render(payment('EXPIRED'));
    expect(expired.page.querySelector('h1')?.textContent).toBe('Payment not completed');
    expect(expired.page.textContent).toContain('nothing was charged');
    expect(expired.page.querySelector('a[href="/shop"]')).not.toBeNull();

    const failed = await render(payment('FAILED'));
    expect(failed.page.textContent).toContain('request it instead');
  });

  it.each(['EXPIRED', 'FAILED'] as const)('leads back to booking when a training was not paid (%s)', async status => {
    const { page } = await render({ ...payment(status), appointment: true });
    expect(page.querySelector('a[href="/book"]')?.textContent).toBe('Choose another slot');
    expect(page.querySelector('a[href="/shop"]')).toBeNull();
  });

  it('asks again until the payment is settled', async () => {
    vi.useFakeTimers({ toFake: ['setInterval', 'clearInterval'] });
    const { fixture, page } = await render(payment('PENDING'));
    expect(page.querySelector('h1')?.textContent).toBe('Confirming your payment…');

    vi.advanceTimersByTime(POLL_EVERY_MS);
    TestBed.tick();
    http.expectOne('/api/me/payments/o1').flush(payment('PAID'));
    await settle(fixture);
    expect(page.querySelector('h1')?.textContent).toBe('Payment received');

    vi.advanceTimersByTime(POLL_EVERY_MS);
    TestBed.tick();
    http.expectOne('/api/me/payments/o1').flush(payment('ACTIVATED'));
    await settle(fixture);
    expect(page.querySelector('h1')?.textContent).toBe("Thank you, it's paid");
  });

  it('stops asking after a while, reassuring the participant', async () => {
    vi.useFakeTimers({ toFake: ['setInterval', 'clearInterval'] });
    const { fixture, page } = await render(payment('PAID'));
    for (let i = 0; i < POLL_TIMES; i++) {
      vi.advanceTimersByTime(POLL_EVERY_MS);
      TestBed.tick();
      http.expectOne('/api/me/payments/o1').flush(payment('PAID'));
      await settle(fixture);
    }
    vi.advanceTimersByTime(POLL_EVERY_MS * 3);
    TestBed.tick();
    http.expectNone('/api/me/payments/o1');
    expect(page.querySelector('h1')?.textContent).toBe('Your payment is being processed');
    expect(page.textContent).toContain('Multibanco');
  });

  it('offers to try again when the payment cannot be loaded', async () => {
    const { fixture, page } = await render('error');
    expect(page.querySelector('[role="alert"]')?.textContent).toContain('could not be loaded');
    (page.querySelector('button') as HTMLButtonElement).click();
    TestBed.tick();
    http.expectOne('/api/me/payments/o1').flush(payment('ACTIVATED'));
    await settle(fixture);
    expect(page.querySelector('h1')?.textContent).toBe("Thank you, it's paid");
  });
});
