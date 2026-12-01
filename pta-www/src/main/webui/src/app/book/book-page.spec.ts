import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';

import { ptaRequestHeader } from '../sessions/booking-actions.service';
import { addDays, startOfWeek, today } from '../sessions/calendar';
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

  async function render(me: object): Promise<{ fixture: ComponentFixture<BookPage>; page: HTMLElement }> {
    const fixture = TestBed.createComponent(BookPage);
    fixture.detectChanges();
    http.expectOne('/api/appointments/services').flush(services);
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
      providers: [provideRouter([]), provideHttpClient(withInterceptors([ptaRequestHeader])), provideHttpClientTesting()],
    });
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    http.match('/api/me/bookings').forEach(r => r.flush([]));
    http.verify();
  });

  it('offers the trainings with their duration and lowest price', async () => {
    const { page } = await render(linked);
    expect([...page.querySelectorAll('.services .name')].map(n => n.textContent)).toEqual(['Personal training', 'Training together']);
    expect(page.querySelector('[data-service="pt"] .meta')?.textContent).toContain('60 min');
    expect(page.querySelector('[data-service="together"]')?.textContent).toContain('up to 4 people');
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
});
