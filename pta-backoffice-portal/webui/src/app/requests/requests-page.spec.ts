import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';

import { ptaRequestHeader, today } from '../api';
import { RequestsPage } from './requests-page';

/** A few turns of the event loop: the page's promises and the reload go on. */
const settle = async () => { for (let i = 0; i < 5; i++) await new Promise(r => setTimeout(r)); };

describe('RequestsPage', () => {
  let http: HttpTestingController;
  const bob = { id: 'r1', customerId: 'c1', customerName: 'Bob Keller', email: 'bob@example.ch', articleId: 'a1',
    articleName: 'Monthly group pass', requestedAt: '2026-11-27T09:00:00Z' };

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideRouter([]), provideHttpClient(withInterceptors([ptaRequestHeader])), provideHttpClientTesting()],
    });
    http = TestBed.inject(HttpTestingController);
  });

  async function render(requests: unknown[], products: unknown[] = []) {
    const fixture = TestBed.createComponent(RequestsPage);
    fixture.detectChanges();
    http.expectOne('/api/subscription-requests').flush(requests);
    http.expectOne('/api/orders/to-collect').flush(products);
    await fixture.whenStable();
    fixture.detectChanges();
    return fixture;
  }

  it('lists the waiting requests with their customer and article', async () => {
    const page = (await render([bob])).nativeElement as HTMLElement;
    const cells = [...page.querySelectorAll('tbody td')].map(td => td.textContent?.trim());
    expect(cells[1]).toContain('Bob Keller');
    expect(cells[2]).toBe('Monthly group pass');
  });

  it('says when nothing is waiting', async () => {
    const page = (await render([])).nativeElement as HTMLElement;
    expect(page.querySelector('.empty')?.textContent).toContain('No request is waiting');
  });

  it('confirms a paid request from today, with the request header', async () => {
    const fixture = await render([bob]);
    const page = fixture.nativeElement as HTMLElement;
    page.querySelector<HTMLButtonElement>('button.is-primary')!.click();

    const confirmation = http.expectOne(r => r.url === '/api/subscription-requests/c1/r1/confirmation');
    expect(confirmation.request.method).toBe('POST');
    expect(confirmation.request.params.get('from')).toBe(today());
    expect(confirmation.request.headers.get('X-PTA-Request')).toBe('1');
    confirmation.flush({ id: 'r1', status: 'CONFIRMED' });
    await settle();
    http.expectOne('/api/subscription-requests').flush([]);
    await settle();
    fixture.detectChanges();
    expect(page.querySelector('.message.is-ok')?.textContent).toContain('Monthly group pass of Bob Keller is confirmed');
  });

  it('shows why a confirmation failed', async () => {
    const fixture = await render([bob]);
    const page = fixture.nativeElement as HTMLElement;
    page.querySelector<HTMLButtonElement>('button.is-primary')!.click();
    http.expectOne(r => r.url.endsWith('/confirmation'))
      .flush({ detail: 'Request r1 is no longer pending.' }, { status: 409, statusText: 'Conflict' });
    await fixture.whenStable();
    fixture.detectChanges();
    expect(page.querySelector('.message[role=alert]')?.textContent).toContain('Request r1 is no longer pending.');
  });

  it('hands over a product paid online, once confirmed', async () => {
    const order = { id: 'o1', customerId: 'c1', customerName: 'Bob Keller', email: 'bob@example.ch', articleName: 'Steel bottle',
      amount: 2400, currency: 'chf', paidAt: '2026-12-27T09:00:00Z' };
    const fixture = await render([], [order]);
    const page = fixture.nativeElement as HTMLElement;
    const row = page.querySelector('section tbody tr')!;
    expect(row.textContent).toMatch(/Bob Keller.*Steel bottle.*24\.00/s);
    const asked = vi.spyOn(window, 'confirm').mockReturnValueOnce(false).mockReturnValueOnce(true);
    const button = row.querySelector<HTMLButtonElement>('button')!;
    button.click();
    http.expectNone('/api/orders/o1/hand-over');
    button.click();
    http.expectOne('/api/orders/o1/hand-over').flush(null);
    await settle();
    http.expectOne('/api/orders/to-collect').flush([]);
    await settle();
    fixture.detectChanges();
    expect(asked).toHaveBeenCalledWith('Steel bottle handed over to Bob Keller?');
    expect(page.querySelector('.message.is-ok')?.textContent).toContain('Steel bottle is handed over to Bob Keller.');
    expect(page.querySelector('section .empty')?.textContent).toContain('No product to hand over');
  });
});
