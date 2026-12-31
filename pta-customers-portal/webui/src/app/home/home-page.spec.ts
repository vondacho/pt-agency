import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed, DeferBlockBehavior } from '@angular/core/testing';
import { provideRouter } from '@angular/router';

import { ptaRequestHeader } from '@pta/webui-kit/api';
import { BookingActions } from '../sessions/booking-actions.service';
import { addDays, today } from '@pta/webui-kit/dates';
import { HomePage } from './home-page';

describe('HomePage', () => {
  let http: HttpTestingController;
  const tomorrow = addDays(today(), 1);

  async function render(me: object): Promise<ComponentFixture<HomePage>> {
    const fixture = TestBed.createComponent(HomePage);
    fixture.detectChanges();
    http.expectOne('/api/me').flush(me);
    await settle(fixture);
    fixture.detectChanges();
    return fixture;
  }


  /** Lets pending promises and effects run, without waiting for open HTTP requests (unlike whenStable). */
  async function settle(f: ComponentFixture<unknown>) {
    await new Promise(resolve => setTimeout(resolve));
    TestBed.tick();
    f.detectChanges();
  }

  beforeEach(() => {
    TestBed.configureTestingModule({
      // the gifts they offered have their own spec
      deferBlockBehavior: DeferBlockBehavior.Manual,
      providers: [provideRouter([]), provideHttpClient(withInterceptors([ptaRequestHeader])), provideHttpClientTesting()],
    });
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    // online payments of a linked participant: none, unless a test answered otherwise
    http.match('/api/me/payments').forEach(request => request.flush([]));
    // and their invitations: clients do not invite here
    http.match('/api/me/invitations').filter(request => !request.cancelled).forEach(request => request.flush({ open: false, left: 0, sent: [] }));
    http.verify();
  });

  it('lists what the participant paid online, in the payment\'s currency', async () => {
    const fixture = await render({ authenticated: true, name: 'Alice', linked: true });
    http.expectOne('/api/me/bookings').flush([]);
    http.expectOne('/api/me/subscriptions').flush({ subscriptions: [], requests: [] });
    http.expectOne('/api/me/profile').flush({ firstName: 'Alice' });
    http.expectOne('/api/me/payments').flush([
      { id: 'o1', articleId: 'm', name: 'Pack 10', amount: 45000, currency: 'eur', startDate: '2026-11-26', status: 'PAID', createdAt: '2026-11-24T10:00:00Z', paidAt: '2026-11-24T10:01:00Z' },
    ]);
    await settle(fixture);
    const page = fixture.nativeElement as HTMLElement;
    expect(page.querySelector('.paid-title')?.textContent).toBe('Paid online');
    expect(page.querySelector('.paid .title')?.textContent).toBe('Pack 10');
    expect(page.querySelector('.paid .meta')?.textContent).toContain('€450.00');
    expect(page.querySelector('.paid .badge')?.textContent).toBe('Being activated');
  });

  it('says what is refunded, whatever was bought', async () => {
    const fixture = await render({ authenticated: true, name: 'Alice', linked: true });
    http.expectOne('/api/me/bookings').flush([]);
    http.expectOne('/api/me/subscriptions').flush({ subscriptions: [], requests: [] });
    http.expectOne('/api/me/profile').flush({ firstName: 'Alice' });
    const paid = (id: string, more: object) => ({ id, articleId: 'm', name: id, amount: 2400, currency: 'eur', startDate: '2026-11-26',
      createdAt: '2026-11-24T10:00:00Z', paidAt: '2026-11-24T10:01:00Z', ...more });
    http.expectOne('/api/me/payments').flush([paid('Pass', { status: 'REFUNDED' }), paid('Video', { status: 'REFUNDED', digital: true }),
      paid('Pack', { status: 'PAID', pack: true, refunding: true }), paid('Gift', { status: 'REFUNDED', gift: true })]);
    await settle(fixture);
    expect([...(fixture.nativeElement as HTMLElement).querySelectorAll('.paid .badge')].map(b => b.textContent))
      .toEqual(['Refunded', 'Refunded', 'Being refunded', 'Refunded']);
  });

  it('keeps the products to collect in sight', async () => {
    const fixture = await render({ authenticated: true, name: 'Alice', linked: true });
    http.expectOne('/api/me/bookings').flush([]);
    http.expectOne('/api/me/subscriptions').flush({ subscriptions: [], requests: [] });
    http.expectOne('/api/me/profile').flush({ firstName: 'Alice' });
    const paid = (id: string, more: object) => ({ id, articleId: 'm', name: id, amount: 2400, currency: 'eur', startDate: '2026-11-26',
      status: 'ACTIVATED', createdAt: '2026-11-24T10:00:00Z', paidAt: '2026-11-24T10:01:00Z', ...more });
    http.expectOne('/api/me/payments').flush([paid('Shirt', { product: true, handedOverAt: '2026-11-25T10:00:00Z' }),
      ...['1', '2', '3', '4', '5'].map(n => paid(`Pass ${n}`, {})), paid('Bottle', { product: true })]);
    await settle(fixture);
    const rows = [...(fixture.nativeElement as HTMLElement).querySelectorAll('.paid li')].map(li => li.textContent!.replace(/\s+/g, ' ').trim());
    expect(rows).toHaveLength(5);
    expect(rows[0]).toMatch(/^Bottle.*To collect at the studio$/);
    expect(rows[1]).toMatch(/^Shirt.*Collected on 25 Nov 2026$/);
  });

  it('welcomes visitors with a way to sign in, the sessions and the shop', async () => {
    const page = (await render({ authenticated: false, linked: false })).nativeElement as HTMLElement;
    expect(page.querySelector('h1')?.textContent).toBe('Train with Operhythm');
    expect([...page.querySelectorAll('.links a')].map(a => a.textContent?.trim())).toEqual(['Sign in', 'See the sessions', 'Subscriptions and passes']);
  });

  it('invites a new account to complete its profile, without asking for personal data here', async () => {
    const page = (await render({ authenticated: true, name: 'Carol', linked: false })).nativeElement as HTMLElement;
    expect(page.querySelector('h1')?.textContent).toBe('Welcome, Carol');
    expect(page.querySelector('.links a.is-primary')?.getAttribute('href')).toBe('/me/complete');
    expect(page.querySelector('input')).toBeNull();
  });

  it('shows the participant\'s next bookings, subscriptions, requests and profile', async () => {
    const fixture = await render({ authenticated: true, name: 'Alice', linked: true });
    http.expectOne('/api/me/bookings').flush([{
      id: 'b1', title: 'Bootcamp', day: tomorrow, start: '10:00:00', stop: '11:00:00', location: 'City park',
      minSeats: 3, maxSeats: 20, bookedSeats: 4, availableSeats: 16, waitlisted: 0, confirmed: true, participantBooking: 'DONE',
    }]);
    http.expectOne('/api/me/subscriptions').flush({
      subscriptions: [{ id: 's1', articleId: 'unlimited', name: 'Unlimited pass', from: '2026-10-24', to: '2027-10-23', expiresSoon: false, upcoming: false },
        { id: 's2', articleId: 'zumba', name: 'Zumba', from: '2026-12-27', to: '2027-01-26', sessions: 1, offered: true, expiresSoon: false, upcoming: false }],
      requests: [{ id: 'r1', articleId: 'pt', name: 'Personal training 10x', requestedAt: '2026-11-23T10:00:00Z', status: 'PENDING' }],
    });
    http.expectOne('/api/me/profile').flush({
      firstName: 'Alice', lastName: 'Martin', email: 'alice@example.ch', phone: '+41791234567',
      delivery: { streetNo: 'Rue du Lac 12', zip: '1003', city: 'Lausanne', region: 'VD', country: 'CH' },
    });
    await settle(fixture);
    fixture.detectChanges();
    const page = fixture.nativeElement as HTMLElement;

    expect(page.querySelector('h1')?.textContent).toBe('My space');
    const booking = page.querySelector('.booking') as HTMLElement;
    expect(booking.querySelector('.title')?.textContent).toBe('Bootcamp');
    expect(booking.querySelector('.mine')?.textContent).toBe("You're booked");
    expect(booking.querySelector('button.action')?.textContent?.trim()).toBe('Cancel booking');
    expect(page.querySelector('.subscription .title')?.textContent).toBe('Unlimited pass');
    expect(page.querySelector('.subscription .badge')?.textContent?.trim()).toBe('Active');
    expect(page.querySelectorAll('.subscription')[1].querySelector('.title')?.textContent).toBe('Free session: Zumba');
    expect(page.querySelectorAll('.subscription')[1].querySelector('.badge')?.textContent?.trim()).toBe('Offered');
    expect(page.querySelector('.request .meta')?.textContent).toContain('awaiting confirmation');
    expect(page.querySelector('.profile dl')?.textContent).toContain('alice@example.ch');
    expect([...page.querySelectorAll('.open a')].map(a => a.getAttribute('href'))).toEqual(['/me/library', '/me/programs', '/me/training']);
  });

  it('lists a session booked elsewhere (the planning) when the participant comes back', async () => {
    const first = await render({ authenticated: true, name: 'Bob', linked: true });
    http.expectOne('/api/me/bookings').flush([]);
    http.expectOne('/api/me/subscriptions').flush({ subscriptions: [], requests: [] });
    http.expectOne('/api/me/profile').flush({ firstName: 'Bob' });
    await settle(first);
    first.destroy();

    // Booked from the planning, while the home page is not shown.
    const booked = TestBed.inject(BookingActions).book('b1');
    http.expectOne('/api/sessions/b1/booking').flush({ session: 'b1', status: 'DONE' });
    await booked;
    TestBed.tick();
    http.expectOne('/api/me/bookings').flush([{
      id: 'b1', title: 'Bootcamp', day: tomorrow, start: '10:00:00', stop: '11:00:00', location: 'City park',
      minSeats: 3, maxSeats: 20, bookedSeats: 4, availableSeats: 16, waitlisted: 0, confirmed: true, participantBooking: 'DONE',
    }]);

    const fixture = TestBed.createComponent(HomePage);
    await settle(fixture);
    fixture.detectChanges();
    expect((fixture.nativeElement as HTMLElement).querySelector('.booking .title')?.textContent).toBe('Bootcamp');
  });

  it('lets the participant cancel a pending request', async () => {
    const fixture = await render({ authenticated: true, name: 'Bob', linked: true });
    http.expectOne('/api/me/bookings').flush([]);
    http.expectOne('/api/me/subscriptions').flush({
      subscriptions: [],
      requests: [{ id: 'r1', articleId: 'monthly', name: 'Monthly group pass', requestedAt: '2026-11-23T10:00:00Z', status: 'PENDING' }],
    });
    http.expectOne('/api/me/profile').flush({ firstName: 'Bob' });
    await settle(fixture);
    fixture.detectChanges();
    const page = fixture.nativeElement as HTMLElement;
    expect(page.querySelector('.bookings .empty')?.textContent).toContain('No booking yet');

    (page.querySelector('.request button') as HTMLButtonElement).click();
    const cancel = http.expectOne('/api/me/subscription-requests/r1');
    expect(cancel.request.method).toBe('DELETE');
    expect(cancel.request.headers.get('X-PTA-Request')).toBe('1');
    cancel.flush(null, { status: 204, statusText: 'No Content' });
    await settle(fixture);
    http.expectOne('/api/me/subscriptions').flush({ subscriptions: [], requests: [] });
    await settle(fixture);
    fixture.detectChanges();
    expect(page.querySelector('.request')).toBeNull();
    expect(page.querySelector('.subscriptions .empty')?.textContent).toContain('No subscription yet');
  });

  it('flags a subscription ending soon, with a way to renew', async () => {
    const fixture = await render({ authenticated: true, name: 'Alice', linked: true });
    http.expectOne('/api/me/bookings').flush([]);
    http.expectOne('/api/me/subscriptions').flush({
      subscriptions: [{ id: 's1', articleId: 'monthly', name: 'Monthly group pass', from: '2026-11-01', to: '2026-11-30', expiresSoon: true, upcoming: false }],
      requests: [],
    });
    http.expectOne('/api/me/profile').flush({ firstName: 'Alice' });
    await settle(fixture);
    fixture.detectChanges();
    const badge = (fixture.nativeElement as HTMLElement).querySelector('.subscription .badge') as HTMLElement;
    expect(badge.textContent).toContain('Ends soon');
    expect(badge.querySelector('a')?.getAttribute('href')).toBe('/shop');
  });

  it('tells that a pass is used up, and links to the shop', async () => {
    const fixture = await render({ authenticated: true, name: 'Carla', linked: true });
    http.expectOne('/api/me/bookings').flush([]);
    http.expectOne('/api/me/subscriptions').flush({
      subscriptions: [{ id: 's1', articleId: 'card', name: 'Group card', from: '2026-11-01', to: '2027-10-31', sessions: 0, expiresSoon: true, upcoming: false }],
      requests: [],
    });
    http.expectOne('/api/me/profile').flush({ firstName: 'Carla' });
    await settle(fixture);
    fixture.detectChanges();
    const badge = (fixture.nativeElement as HTMLElement).querySelector('.subscription .badge') as HTMLElement;
    expect(badge.textContent).toContain('Used up');
    expect(badge.querySelector('a')?.getAttribute('href')).toBe('/shop');
  });
});
