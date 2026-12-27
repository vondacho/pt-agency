import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';

import { ptaRequestHeader } from '../api';
import { GiftsPage } from './gifts-page';
import { NAVIGATE_AWAY } from './gifts.service';

const settle = async () => { for (let i = 0; i < 5; i++) await new Promise(r => setTimeout(r)); };

describe('GiftsPage', () => {
  let http: HttpTestingController;
  let leftFor: string | undefined;
  const base = { article: 'Card 10', createdAt: '2026-12-01T10:00:00Z', expiresAt: '2027-12-01T10:00:00Z', resends: 0 };
  const mine = {
    articles: [{ id: 'card', name: 'Card 10', price: 120 }], currency: 'CHF',
    offered: [
      { ...base, id: 'g1', address: 'guest@example.test', state: 'SENT', resends: 3, amount: 12000, currency: 'chf' },
      { ...base, id: 'g2', address: 'late@example.test', state: 'UNPAID' },
      { ...base, id: 'g3', state: 'USED', amount: 12000, currency: 'chf' }],
  };

  beforeEach(() => {
    sessionStorage.clear();
    leftFor = undefined;
    TestBed.configureTestingModule({ providers: [provideHttpClient(withInterceptors([ptaRequestHeader])), provideHttpClientTesting(),
      { provide: NAVIGATE_AWAY, useValue: (url: string) => (leftFor = url) }] });
    http = TestBed.inject(HttpTestingController);
  });
  afterEach(() => http.verify());

  async function render(answer: object = mine, inputs: Record<string, string> = {}) {
    const fixture = TestBed.createComponent(GiftsPage);
    for (const [name, value] of Object.entries(inputs)) fixture.componentRef.setInput(name, value);
    const step = async () => { await settle(); fixture.detectChanges(); };
    fixture.detectChanges();
    const list = async () => { http.expectOne('/api/gifts').flush(answer); await step(); };
    await list();
    return { step, list, page: fixture.nativeElement as HTMLElement };
  }
  const button = (root: Element, text: string) => [...root.querySelectorAll('button')].find(b => b.textContent?.trim() === text)!;
  const type = (page: Element, name: string, value: string, event = 'input') => {
    const field = page.querySelector<HTMLInputElement>(`[name=${name}]`)!;
    field.value = value;
    field.dispatchEvent(new Event(event));
  };

  it('offers a pass and leaves to pay it', async () => {
    const { step, list, page } = await render();
    type(page, 'address', 'new@example.test');
    type(page, 'article', 'card', 'change');
    await step();
    expect(page.querySelector('[type=submit]')?.textContent).toMatch(/Pay CHF.120.00 and offer/);
    const send = async (answer: object) => {
      page.querySelector('[data-offer] form')!.dispatchEvent(new Event('submit'));
      const call = http.expectOne(r => r.method === 'POST');
      call.flush(answer);
      await step();
      return call.request.body;
    };
    expect(await send({ id: 'g4', checkoutUrl: 'https://checkout.stripe.test/1' })).toEqual({ address: 'new@example.test', language: 'en', message: '', article: 'card' });
    expect(leftFor).toBe('https://checkout.stripe.test/1');
    // no payment page: the gift waits, nothing charged
    await send({ id: 'g5' });
    await list();
    expect(page.querySelector('[role=alert]')?.textContent).toContain('nothing was charged');
  });

  it('pays or cancels one not paid; a paid one is the owner’s to cancel', async () => {
    const { step, list, page } = await render();
    const row = (id: string) => page.querySelector(`[data-gift=${id}]`)!;
    expect([...row('g1').querySelectorAll('button')].map(b => b.textContent?.trim())).toEqual(['Send again']);
    expect(row('g3').querySelectorAll('button')).toHaveLength(0);
    button(row('g2'), 'Pay').click();
    http.expectOne('/api/gifts/g2/payment').flush({ checkoutUrl: 'https://checkout.stripe.test/2' });
    await step();
    expect(leftFor).toBe('https://checkout.stripe.test/2');
    button(row('g2'), 'Cancel').click();
    http.expectOne(r => r.method === 'DELETE' && r.url === '/api/gifts/g2').flush(null);
    await step();
    await list();
    expect(page.querySelector('[role=status]')?.textContent).toBe('Gift to late@example.test cancelled.');
  });

  it('tells how the payment went, once back', async () => {
    const said = async (inputs: Record<string, string>, status?: string) => {
      const { step, list, page } = await render(mine, inputs);
      if (status) {
        http.expectOne('/api/gifts/payments/o1').flush({ status });
        await step();
        await list();
      }
      return page.querySelector('[data-payment]')?.textContent;
    };
    expect(await said({ order: 'o1' }, 'ACTIVATED')).toContain('your gift is sent');
    expect(await said({ order: 'o1' }, 'REFUNDED')).toContain('refunded in full');
    expect(await said({ order: 'o1' }, 'EXPIRED')).toContain('Nothing was charged');
    expect(await said({ cancelled: '1' })).toContain('Nothing was charged');
    expect(await said({})).toBeUndefined();
  });

  it('says why they cannot offer, or that nothing can be offered', async () => {
    const closed = (await render({ ...mine, obstacle: 'NO_PAYMENT' })).page;
    expect(closed.querySelector('[data-offer]')).toBeNull();
    expect(closed.querySelector('.message')?.textContent).toContain('only the owner');
    const { page } = await render({ ...mine, articles: [], offered: [] });
    expect(page.querySelector('form')).toBeNull();
    expect(page.querySelector('.empty')).toBeTruthy();
  });
});
