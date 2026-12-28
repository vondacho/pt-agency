import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';

import { ptaRequestHeader } from '../sessions/booking-actions.service';
import { addDays, startOfWeek, today } from '../sessions/calendar';
import { NAVIGATE_AWAY } from '../shop/payment.service';
import { BookPage } from './book-page';

describe('BookPage', () => {
  let http: HttpTestingController;
  const monday = addDays(startOfWeek(today()), 7);
  const services = [
    { id: 'pt', name: 'Personal training', durationMinutes: 60, maxPeople: 1, equipmentIncluded: false,
      formats: [{ format: 'HOME', price: 110 }, { format: 'REMOTE', price: 70 }, { format: 'GYM', price: 90 }] },
    { id: 'together', name: 'Training together', durationMinutes: 60, maxPeople: 4, equipmentIncluded: true,
      formats: [{ format: 'HOME', price: 140 }] },
  ];
  const linked = { authenticated: true, name: 'Alice', linked: true };

  /** Lets pending promises and effects run, without waiting for open HTTP requests (unlike whenStable). */
  async function settle(f: ComponentFixture<unknown>) {
    await new Promise(resolve => setTimeout(resolve));
    TestBed.tick();
    f.detectChanges();
  }

  let leftFor: string | undefined;

  async function render(me: object, online = false, payment?: string, offered: object[] = services): Promise<{ fixture: ComponentFixture<BookPage>; page: HTMLElement }> {
    const fixture = TestBed.createComponent(BookPage);
    if (payment) {
      fixture.componentRef.setInput('payment', payment);
      fixture.componentRef.setInput('held', 'held-1');
    }
    fixture.detectChanges();
    http.match('/api/catalogue').forEach(r => r.flush([]));
    http.expectOne('/api/catalogue/payment').flush({ online });
    http.expectOne('/api/appointments/services').flush(offered);
    http.expectOne('/api/appointments/gyms').flush([{ id: 'g1', name: 'Studio Lisboa' }]);
    http.expectOne('/api/me').flush(me);
    await settle(fixture);
    http.match('/api/me/profile').forEach(r => r.flush({ firstName: 'Alice', delivery: { streetNo: 'Rua Augusta 1', zip: '1100-054', city: 'Lisboa' } }));
    http.match('/api/me/bookings').forEach(r => r.flush([]));
    await settle(fixture);
    return { fixture, page: fixture.nativeElement as HTMLElement };
  }

  function click(page: HTMLElement, selector: string) {
    (page.querySelector(selector) as HTMLElement).click();
  }

  async function chooseHomeSlot(fixture: ComponentFixture<BookPage>, page: HTMLElement) {
    click(page, '[data-service="pt"]');
    fixture.detectChanges();
    click(page, '[data-format="HOME"]');
    await settle(fixture);
    const slots = http.expectOne(r => r.url === '/api/appointments/slots');
    expect(slots.request.params.get('service')).toBe('pt');
    expect(slots.request.params.get('format')).toBe('HOME');
    expect(slots.request.params.get('postcode')).toBe('1100-054');
    slots.flush([{ start: `${monday}T09:00:00`, end: `${monday}T10:00:00` }, { start: `${monday}T10:30:00`, end: `${monday}T11:30:00` }]);
    await settle(fixture);
    expect([...page.querySelectorAll('.time')].map(b => b.textContent?.trim())).toEqual(['09:00', '10:30']);
    click(page, `[data-start="${monday}T09:00:00"]`);
    fixture.detectChanges();
  }

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideRouter([]), provideHttpClient(withInterceptors([ptaRequestHeader])), provideHttpClientTesting(),
        { provide: NAVIGATE_AWAY, useValue: (url: string) => (leftFor = url) }],
    });
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    leftFor = undefined;
    http.match('/api/catalogue').forEach(r => r.flush([]));
    http.match('/api/me/bookings').forEach(r => r.flush([]));
    http.verify();
  });

  it('offers the trainings with their duration and lowest price', async () => {
    const { page } = await render(linked);
    expect([...page.querySelectorAll('.services .name')].map(n => n.textContent)).toEqual(['Personal training', 'Training together']);
    expect(page.querySelector('[data-service="pt"] .meta')?.textContent).toContain('60 min');
    expect(page.querySelector('[data-service="together"]')?.textContent).toContain('up to 4 people');
  });

  describe('the trial', () => {
    const withTrial = [{ ...services[0], trial: { id: 'pt-trial', name: 'Personal training trial', price: 20 } }, services[1]];

    it('is offered to a newcomer who chooses the training it opens', async () => {
      const { fixture, page } = await render({ ...linked, newcomer: true }, false, undefined, withTrial);
      expect(page.querySelector('.try')).toBeNull();
      click(page, '[data-service="pt"]');
      fixture.detectChanges();
      expect(page.querySelector('.try')?.textContent).toContain('New here? Try it with Personal training trial, for');
      expect(page.querySelector('.try a[href="/shop"]')).not.toBeNull();
      click(page, '[data-service="together"]');
      await settle(fixture);
      http.match(r => r.url === '/api/appointments/slots').forEach(r => r.flush([]));
      await settle(fixture);
      expect(page.querySelector('.try')).toBeNull();
    });

    it('is not offered to who has already been a customer', async () => {
      const { fixture, page } = await render({ ...linked, newcomer: false }, false, undefined, withTrial);
      click(page, '[data-service="pt"]');
      fixture.detectChanges();
      expect(page.querySelector('.try')).toBeNull();
    });
  });

  it('books a home session at the participant\'s address in a free slot', async () => {
    const { fixture, page } = await render(linked);
    await chooseHomeSlot(fixture, page);
    expect(page.querySelector('.confirm .summary')?.textContent).toContain('Rua Augusta 1, 1100-054 Lisboa');

    click(page, '.confirm .action.is-primary');
    const request = http.expectOne('/api/me/appointments');
    expect(request.request.headers.get('X-PTA-Request')).toBe('1');
    expect(request.request.body).toEqual({ service: 'pt', format: 'HOME', start: `${monday}T09:00:00`, people: 1,
      address: 'Rua Augusta 1, Lisboa', postcode: '1100-054', venue: undefined });
    request.flush({ id: 's1', title: 'Personal training', day: monday, start: '09:00:00', stop: '10:00:00',
      location: 'Rua Augusta 1, Lisboa, 1100-054', bookedSeats: 1, waitlisted: 0, confirmed: true, participantBooking: 'DONE', format: 'HOME' });
    await settle(fixture);
    expect(page.querySelector('.done h2')?.textContent).toBe('It is booked');
  });

  it('says a slot taken meanwhile and asks for the free slots again', async () => {
    const { fixture, page } = await render(linked);
    await chooseHomeSlot(fixture, page);
    click(page, '.confirm .action.is-primary');
    http.expectOne('/api/me/appointments').flush({ code: 'SlotNotFree', detail: 'taken' }, { status: 409, statusText: 'Conflict' });
    await settle(fixture);
    expect(page.querySelector('.confirm')).toBeNull();
    expect(page.querySelector('[role="alert"]')?.textContent).toContain('This slot was just taken');
    http.expectOne(r => r.url === '/api/appointments/slots').flush([{ start: `${monday}T10:30:00`, end: `${monday}T11:30:00` }]);
    await settle(fixture);
    expect([...page.querySelectorAll('.time')].map(b => b.textContent?.trim())).toEqual(['10:30']);
  });

  it('sends a participant without a pass to the shop', async () => {
    const { fixture, page } = await render(linked);
    await chooseHomeSlot(fixture, page);
    click(page, '.confirm .action.is-primary');
    http.expectOne('/api/me/appointments').flush({ code: 'NoActiveSubscription', detail: '-' }, { status: 422, statusText: 'Unprocessable' });
    await settle(fixture);
    const alert = page.querySelector('.confirm [role="alert"]') as HTMLElement;
    expect(alert.textContent).toContain('You need a pass giving access to this training.');
    expect(alert.querySelector('a')?.getAttribute('href')).toBe('/shop');
  });

  it('invites a visitor to sign in to book', async () => {
    const { fixture, page } = await render({ authenticated: false, linked: false });
    click(page, '[data-service="pt"]');
    fixture.detectChanges();
    click(page, '[data-format="REMOTE"]');
    await settle(fixture);
    http.expectOne(r => r.url === '/api/appointments/slots').flush([{ start: `${monday}T18:00:00`, end: `${monday}T19:00:00` }]);
    await settle(fixture);
    click(page, `[data-start="${monday}T18:00:00"]`);
    fixture.detectChanges();
    expect(page.querySelector('.confirm a.action')?.getAttribute('href')).toMatch(/^\/login\?/);
  });

  it('pays for the session alone and sends the participant to the payment page', async () => {
    const { fixture, page } = await render(linked, true);
    await chooseHomeSlot(fixture, page);
    const pay = page.querySelector('.confirm .action.pay') as HTMLButtonElement;
    expect(pay.textContent?.trim().replace(/\s+/g, ' ')).toBe('Pay CHF 110 and book');
    expect(page.querySelector('.confirm .action.is-primary')?.textContent?.trim()).toBe('Book with my pass');

    pay.click();
    const request = http.expectOne(r => r.url === '/api/me/appointments/checkout');
    expect(request.request.params.get('language')).toBe('en');
    expect(request.request.body.format).toBe('HOME');
    request.flush({ id: 'o1', checkoutUrl: 'https://checkout.stripe.test/c/pay/cs_1' });
    await settle(fixture);
    expect(leftFor).toBe('https://checkout.stripe.test/c/pay/cs_1');
  });

  it.each([[204, 'the slot is free again.'], [502, 'free again within 35 minutes']])(
    'frees the slot of a participant back without paying (%i: %s)', async (status, said) => {
      const { fixture, page } = await render(linked, true, 'cancelled');
      expect(page.querySelector('[role="status"]')).toBeNull();
      const release = http.expectOne('/api/me/appointments/holds/held-1');
      expect(release.request.method).toBe('DELETE');
      release.flush(null, { status, statusText: '-' });
      await settle(fixture);
      expect(page.querySelector('[role="status"]')?.textContent).toContain('nothing was charged');
      expect(page.querySelector('[role="status"]')?.textContent).toContain(said);
    });
});
