import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';

import { ptaRequestHeader } from '../api';
import { GiftsPage } from './gifts-page';
import { NAVIGATE_AWAY } from './gifts.service';

const settle = async () => { for (let i = 0; i < 5; i++) await new Promise(r => setTimeout(r)); };

describe('GiftsPage', () => {
  let http: HttpTestingController;
  let leftFor: string | undefined;
  const base = { giver: 'Lia', giverKind: 'OWNER', language: 'fr', article: 'Card 10', createdAt: '2026-12-01T10:00:00Z', expiresAt: '2027-12-01T10:00:00Z', resends: 3 };
  const gifts = [
    { ...base, id: 'g1', address: 'guest@example.test', state: 'SENT' },
    { ...base, id: 'g2', address: null, state: 'USED', customer: { id: 'c9', name: 'Gina Guest' } },
    { ...base, id: 'g3', address: 'x@example.test', state: 'SENT', resends: 0 }];
  const article = (id: string, profile: string[], more = {}) => ({ id, name: id, profile, onSale: true, clients: true, price: 120, ...more });
  const articles = [article('card', ['PASS']), article('year', ['SUBSCRIPTION']), article('trial', ['PASS', 'TRIAL']), article('zumba', ['SESSION']),
    article('old', ['PASS'], { onSale: false }), article('towel', ['PRODUCT'])];

  beforeEach(() => {
    sessionStorage.clear();
    leftFor = undefined;
    TestBed.configureTestingModule({
      providers: [provideRouter([]), provideHttpClient(withInterceptors([ptaRequestHeader])), provideHttpClientTesting(),
        { provide: NAVIGATE_AWAY, useValue: (url: string) => (leftFor = url) }],
    });
    http = TestBed.inject(HttpTestingController);
  });
  afterEach(() => http.verify());

  async function render(owner = true, obstacle: string | null = null, list: object[] = gifts, inputs: Record<string, string> = {}) {
    const fixture = TestBed.createComponent(GiftsPage);
    for (const [name, value] of Object.entries(inputs)) fixture.componentRef.setInput(name, value);
    const step = async () => { await settle(); fixture.detectChanges(); };
    fixture.detectChanges();
    http.expectOne('/api/me').flush({ name: 'x', staff: true, owner });
    await step();
    http.expectOne('/api/gifts').flush(list);
    http.expectOne('/api/gifts/availability').flush({ obstacle });
    http.expectOne('/api/articles').flush(articles);
    await step();
    return { step, page: fixture.nativeElement as HTMLElement };
  }
  const button = (root: Element, text: string) => [...root.querySelectorAll('button')].find(b => b.textContent?.trim() === text);
  const type = (page: Element, name: string, value: string, event = 'input') => {
    const field = page.querySelector<HTMLInputElement>(`[name=${name}]`)!;
    field.value = value;
    field.dispatchEvent(new Event(event));
  };

  it('offers a subscription or a pass on sale, with a message', async () => {
    const { step, page } = await render();
    expect([...page.querySelectorAll<HTMLOptionElement>('[name=article] option')].map(o => o.value)).toEqual(['', 'card', 'year']);
    type(page, 'address', ' new@example.test ');
    type(page, 'message', 'Well done!');
    await step();
    expect(button(page, 'Send the gift')!.disabled).toBe(true);
    type(page, 'article', 'card', 'change');
    await step();
    expect(button(page, 'Send the gift')!.disabled).toBe(false);
    page.querySelector('[data-offer] form')!.dispatchEvent(new Event('submit'));
    const call = http.expectOne(r => r.method === 'POST');
    expect(call.request.body).toEqual({ address: 'new@example.test', language: 'en', message: 'Well done!', article: 'card' });
    call.flush({ ...base, id: 'g4', address: 'new@example.test', state: 'SENT' });
    await step();
    http.expectOne('/api/gifts').flush(gifts);
    await step();
    expect(page.querySelector('[role=status]')?.textContent).toBe('Gift sent to new@example.test.');
    expect(page.querySelector<HTMLTextAreaElement>('[name=message]')!.value).toBe('');
  });

  it('sends again to a corrected address while it may, and cancels', async () => {
    const { step, page } = await render();
    const row = (id: string) => page.querySelector(`[data-gift=${id}]`)!;
    expect(row('g2').querySelector('a')?.getAttribute('href')).toBe('/customers/c9');
    expect(row('g2').querySelectorAll('button')).toHaveLength(0);
    expect(button(row('g3'), 'Send again')).toBeUndefined();
    button(row('g1'), 'Send again')!.click();
    await step();
    type(page, 'newAddress', 'right@example.test');
    page.querySelector('[data-again] form')!.dispatchEvent(new Event('submit'));
    const call = http.expectOne('/api/gifts/g1/resend');
    expect(call.request.body).toEqual({ address: 'right@example.test' });
    call.flush({ ...base, id: 'g1', address: 'right@example.test', state: 'SENT', resends: 2 });
    await step();
    http.expectOne('/api/gifts').flush(gifts);
    await step();
    expect(page.querySelector('[data-again]')).toBeNull();
    button(row('g1'), 'Cancel')!.click();
    http.expectOne(r => r.method === 'DELETE' && r.url === '/api/gifts/g1').flush({ detail: 'This gift is no longer open: USED.' }, { status: 409, statusText: 'Conflict' });
    await step();
    expect(page.querySelector('[role=alert]')?.textContent).toBe('This gift is no longer open: USED.');
  });

  describe('of the staff', () => {
    const own = [{ ...base, id: 'g1', address: 'guest@example.test', state: 'SENT', giverKind: 'STAFF', amount: 12000, currency: 'chf' },
      { ...base, id: 'g5', address: 'late@example.test', state: 'UNPAID', giverKind: 'STAFF' }];

    it('are paid', async () => {
      const { step, page } = await render(false, null, own);
      expect([...page.querySelectorAll<HTMLOptionElement>('[name=article] option')].map(o => o.value)).toEqual(['', 'card', 'year']);
      type(page, 'address', 'new@example.test');
      type(page, 'article', 'card', 'change');
      await step();
      expect(page.querySelector('[type=submit]')?.textContent).toMatch(/Pay CHF.120.00 and offer/);
      page.querySelector('[data-offer] form')!.dispatchEvent(new Event('submit'));
      http.expectOne(r => r.method === 'POST').flush({ id: 'g6', checkoutUrl: 'https://checkout.stripe.test/1' });
      await step();
      expect(leftFor).toBe('https://checkout.stripe.test/1');
      const buttons = (id: string) => [...page.querySelectorAll(`[data-gift=${id}] button`)].map(b => b.textContent?.trim());
      expect(buttons('g1')).toEqual(['Send again']);
      expect(buttons('g5')).toEqual(['Pay', 'Cancel']);
    });

    it('are followed once back from the payment page', async () => {
      const { step, page } = await render(false, null, own, { order: 'o1' });
      http.expectOne('/api/gifts/payments/o1').flush({ status: 'ACTIVATED' });
      await step();
      http.expectOne('/api/gifts').flush(own);
      await step();
      expect(page.querySelector('[data-payment]')?.textContent).toContain('your gift is sent');
    });

    it('need online payments', async () => {
      const { page } = await render(false, 'NO_PAYMENT', own);
      expect(page.querySelector('[data-offer]')).toBeNull();
      expect(page.querySelector('.message')?.textContent).toContain('only the owner');
    });

    it('wait while payments do not answer', async () => {
      const { page } = await render(false, 'PAYMENT_UNAVAILABLE', own);
      expect(page.querySelector('[data-offer]')).toBeNull();
      expect(page.querySelector('.message')?.textContent).toContain('temporarily unavailable');
    });
  });

  it('refunds a paid one nobody used, once confirmed', async () => {
    const paid = { ...base, id: 'p1', address: 'guest@example.test', state: 'SENT', giver: 'Marco', giverKind: 'COACH', amount: 12000, currency: 'chf', refundable: true };
    const { step, page } = await render(true, null, [paid]);
    expect(button(page.querySelector('[data-gift=p1]')!, 'Cancel')).toBeUndefined();
    button(page.querySelector('[data-gift=p1]')!, 'Cancel and refund')!.click();
    await step();
    const panel = page.querySelector('[data-refund]')!;
    expect(panel.textContent).toMatch(/CHF.120.00 goes back to Marco/);
    button(panel, 'Cancel and refund')!.click();
    http.expectOne(r => r.method === 'POST' && r.url === '/api/gifts/p1/refund').flush({ amount: 12000, currency: 'chf' });
    await step();
    http.expectOne('/api/gifts').flush([{ ...paid, state: 'REFUNDED', refundable: false }]);
    await step();
    expect(page.querySelector('[role=status]')?.textContent).toMatch(/CHF.120.00 refunded/);
    expect(page.querySelector('[data-refund]')).toBeNull();
    expect(page.querySelectorAll('[data-gift=p1] button')).toHaveLength(0);
  });

  it('says why nobody can offer', async () => {
    const { page } = await render(true, 'DEMO');
    expect(page.querySelector('[data-offer]')).toBeNull();
    expect(page.querySelector('.message')?.textContent).toContain('demonstration');
  });
});
