import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';

import { ptaRequestHeader } from '../api';
import { GiftsPage } from './gifts-page';

const settle = async () => { for (let i = 0; i < 5; i++) await new Promise(r => setTimeout(r)); };

describe('GiftsPage', () => {
  let http: HttpTestingController;
  const base = { giver: 'Lia', giverKind: 'OWNER', language: 'fr', article: 'Card 10', createdAt: '2026-12-01T10:00:00Z', expiresAt: '2027-12-01T10:00:00Z', resends: 3 };
  const gifts = [
    { ...base, id: 'g1', address: 'guest@example.test', state: 'SENT' },
    { ...base, id: 'g2', address: null, state: 'USED', customer: { id: 'c9', name: 'Gina Guest' } },
    { ...base, id: 'g3', address: 'x@example.test', state: 'SENT', resends: 0 }];
  const article = (id: string, profile: string[], more = {}) => ({ id, name: id, profile, onSale: true, clients: true, ...more });
  const articles = [article('card', ['PASS']), article('year', ['SUBSCRIPTION']), article('trial', ['PASS', 'TRIAL']), article('zumba', ['SESSION']),
    article('old', ['PASS'], { onSale: false }), article('towel', ['PRODUCT'])];

  beforeEach(() => {
    sessionStorage.clear();
    TestBed.configureTestingModule({
      providers: [provideRouter([]), provideHttpClient(withInterceptors([ptaRequestHeader])), provideHttpClientTesting()],
    });
    http = TestBed.inject(HttpTestingController);
  });
  afterEach(() => http.verify());

  async function render(owner = true, obstacle: string | null = null) {
    const fixture = TestBed.createComponent(GiftsPage);
    const step = async () => { await settle(); fixture.detectChanges(); };
    fixture.detectChanges();
    http.expectOne('/api/me').flush({ name: 'x', staff: true, owner });
    await step();
    if (owner) {
      http.expectOne('/api/gifts').flush(gifts);
      http.expectOne('/api/gifts/availability').flush({ obstacle });
      http.expectOne('/api/articles').flush(articles);
      await step();
    }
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

  it('is the owner’s only', async () => {
    const { page } = await render(false);
    expect(page.querySelector('form')).toBeNull();
    expect(page.textContent).toContain('Only the owner offers');
  });

  it('says why nobody can offer', async () => {
    const { page } = await render(true, 'DEMO');
    expect(page.querySelector('[data-offer]')).toBeNull();
    expect(page.querySelector('.message')?.textContent).toContain('demonstration');
  });
});
