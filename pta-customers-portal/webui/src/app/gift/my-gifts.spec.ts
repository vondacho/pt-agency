import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';

import { ptaRequestHeader } from '../sessions/booking-actions.service';
import { NAVIGATE_AWAY } from '../shop/payment.service';
import { MyGifts } from './my-gifts';

const settle = async () => { for (let i = 0; i < 5; i++) await new Promise(r => setTimeout(r)); };

describe('MyGifts', () => {
  let http: HttpTestingController;
  let leftFor: string | undefined;
  const base = { article: 'Card 10', createdAt: '2026-12-01T10:00:00Z', expiresAt: '2027-12-01T10:00:00Z', resends: 0 };
  const gifts = [
    { ...base, id: 'g1', address: 'guest@example.test', state: 'SENT', resends: 3 },
    { ...base, id: 'g2', state: 'USED' },
    { ...base, id: 'g3', address: 'late@example.test', state: 'UNPAID' },
    { ...base, id: 'g4', state: 'REFUNDED' }];

  beforeEach(() => {
    leftFor = undefined;
    TestBed.configureTestingModule({ providers: [provideHttpClient(withInterceptors([ptaRequestHeader])), provideHttpClientTesting(),
      { provide: NAVIGATE_AWAY, useValue: (url: string) => (leftFor = url) }] });
    http = TestBed.inject(HttpTestingController);
  });
  afterEach(() => http.verify());

  async function render(mine: object[], unpaid = false) {
    const fixture = TestBed.createComponent(MyGifts);
    fixture.componentRef.setInput('unpaid', unpaid);
    const update = async (list: object[]) => {
      fixture.detectChanges();
      http.expectOne('/api/me/gifts').flush(list);
      await settle();
      fixture.detectChanges();
    };
    await update(mine);
    const page = fixture.nativeElement as HTMLElement;
    const button = (id: string, text: string) => [...page.querySelectorAll<HTMLElement>(`[data-gift=${id}] button`)].find(b => b.textContent?.trim() === text)!;
    return { fixture, update, page, button };
  }

  it('is not there until they offer one', async () => {
    expect((await render([], true)).page.textContent?.trim()).toBe('');
  });

  it('lists those to pay first, with what became of the others', async () => {
    const { page, button } = await render(gifts, true);
    expect([...page.querySelectorAll('li')].map(l => l.getAttribute('data-gift'))).toEqual(['g3', 'g1', 'g2', 'g4']);
    expect(page.querySelector('[role=status]')?.textContent).toContain('Nothing was charged');
    expect(page.querySelector('[data-gift=g2]')?.textContent).toContain('Received');
    expect(page.querySelectorAll('[data-gift=g2] button, [data-gift=g4] button')).toHaveLength(0);
    // paid: the owner's to cancel
    expect(button('g1', 'Cancel')).toBeUndefined();
  });

  it('pays one that waits, or cancels it', async () => {
    const { update, page, button } = await render(gifts);
    button('g3', 'Pay').click();
    http.expectOne('/api/me/gifts/g3/payment').flush({ checkoutUrl: 'https://checkout.stripe.test/1' });
    await settle();
    expect(leftFor).toBe('https://checkout.stripe.test/1');
    await update(gifts);
    button('g3', 'Cancel').click();
    http.expectOne(r => r.method === 'DELETE' && r.url === '/api/me/gifts/g3').flush(null);
    await settle();
    await update(gifts.filter(g => g.id !== 'g3'));
    expect(page.querySelector('.done')?.textContent).toBe('Gift to late@example.test cancelled.');
  });

  it('sends one again to a corrected address', async () => {
    const { fixture, update, page, button } = await render(gifts);
    button('g1', 'Send again').click();
    fixture.detectChanges();
    const address = page.querySelector<HTMLInputElement>('[name=newAddress]')!;
    expect(address.value).toBe('guest@example.test');
    address.value = 'right@example.test';
    address.dispatchEvent(new Event('input'));
    page.querySelector('form')!.dispatchEvent(new Event('submit'));
    const call = http.expectOne('/api/me/gifts/g1/resend');
    expect(call.request.body).toEqual({ address: 'right@example.test' });
    call.flush({});
    await settle();
    await update(gifts);
    expect(page.querySelector('.done')?.textContent).toContain('right@example.test');
    expect(page.querySelector('form')).toBeNull();
  });
});
