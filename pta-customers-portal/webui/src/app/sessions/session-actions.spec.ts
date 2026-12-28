import { provideRouter } from '@angular/router';
import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';

import { ptaRequestHeader } from './booking-actions.service';
import { SessionActions } from './session-actions';
import { Me, Session } from './session.model';

describe('SessionActions', () => {
  let http: HttpTestingController;
  let fixture: ComponentFixture<SessionActions>;
  let changes: number;

  const alice: Me = { authenticated: true, name: 'Alice', linked: true };
  const session: Session = {
    id: 'f0000000-0000-0000-0000-000000000001',
    title: 'Small group HIIT',
    day: '2026-11-24',
    start: '18:00:00',
    stop: '19:00:00',
    location: 'Studio B',
    minSeats: 2,
    maxSeats: 5,
    bookedSeats: 3,
    availableSeats: 2,
    waitlisted: 0,
    confirmed: true,
  };

  function render(me: Me, overrides: Partial<Session> = {}) {
    fixture = TestBed.createComponent(SessionActions);
    fixture.componentRef.setInput('session', { ...session, ...overrides });
    fixture.componentRef.setInput('me', me);
    changes = 0;
    fixture.componentInstance.changed.subscribe(() => changes++);
    fixture.detectChanges();
    return fixture.nativeElement as HTMLElement;
  }

  const button = () => (fixture.nativeElement as HTMLElement).querySelector('button.action') as HTMLButtonElement;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideRouter([]), provideHttpClient(withInterceptors([ptaRequestHeader])), provideHttpClientTesting()],
    });
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  it('invites anonymous visitors to sign in', () => {
    const card = render({ authenticated: false, linked: false });
    const link = card.querySelector('a.action') as HTMLAnchorElement;
    expect(link.textContent?.trim()).toBe('Sign in to book');
    expect(link.getAttribute('href')).toMatch(/^\/login\?pta_mode=(light|dark)&ui_locales=en$/);
    expect(card.querySelector('button')).toBeNull();
  });

  it('books for the signed-in participant, marked as an SPA request, then asks for a reload', async () => {
    render(alice);
    expect(button().textContent?.trim()).toBe('Book');

    button().click();
    fixture.detectChanges();
    expect(button().disabled).toBe(true);
    expect(button().textContent?.trim()).toBe('Booking…');

    const request = http.expectOne('/api/sessions/f0000000-0000-0000-0000-000000000001/booking');
    expect(request.request.method).toBe('POST');
    expect(request.request.headers.get('X-PTA-Request')).toBe('1');
    request.flush({ session: session.id, status: 'DONE' }, { status: 201, statusText: 'Created' });
    await new Promise(resolve => setTimeout(resolve));
    await fixture.whenStable();
    fixture.detectChanges();

    expect(changes).toBe(1);
    expect(button().disabled).toBe(false);
  });

  it('cancels an own booking', async () => {
    const card = render(alice, { participantBooking: 'DONE' });
    expect(card.querySelector('.mine')?.textContent).toBe("You're booked");
    expect(button().textContent?.trim()).toBe('Cancel booking');

    button().click();
    const request = http.expectOne('/api/sessions/f0000000-0000-0000-0000-000000000001/booking');
    expect(request.request.method).toBe('DELETE');
    request.flush(null, { status: 204, statusText: 'No Content' });
    await fixture.whenStable();
    expect(changes).toBe(1);
  });

  it('offers the waiting list when the session is full', () => {
    render(alice, { bookedSeats: 5, availableSeats: 0 });
    expect(button().textContent?.trim()).toBe('Join waiting list');
  });

  it('shows why a booking failed and keeps the session as is', async () => {
    const card = render(alice);
    button().click();
    http.expectOne('/api/sessions/f0000000-0000-0000-0000-000000000001/booking').flush(
      { status: 422, code: 'NoActiveSubscription', detail: 'x' },
      { status: 422, statusText: 'Unprocessable Content' });
    await fixture.whenStable();
    fixture.detectChanges();

    expect(card.querySelector('[role="alert"]')?.textContent).toContain('You need a subscription or a pass giving access to this session.');
    expect(card.querySelector('[role="alert"] a')?.getAttribute('href')).toBe('/shop');
    expect(changes).toBe(0);
  });

  it('never shows the words of the server', async () => {
    const card = render(alice);
    button().click();
    http.expectOne('/api/sessions/f0000000-0000-0000-0000-000000000001/booking').flush(
      { status: 422, code: 'Unheard', detail: 'internal words' }, { status: 422, statusText: 'Unprocessable Content' });
    await fixture.whenStable();
    fixture.detectChanges();
    expect(card.querySelector('[role="alert"]')?.textContent?.trim()).toBe('Something went wrong. Please try again.');
    expect(card.querySelector('[role="alert"] a')).toBeNull();
  });

  it('asks to sign in again when the session expired', async () => {
    const card = render(alice);
    button().click();
    http.expectOne('/api/sessions/f0000000-0000-0000-0000-000000000001/booking').flush(null, { status: 401, statusText: 'Unauthorized' });
    await fixture.whenStable();
    fixture.detectChanges();
    expect(card.querySelector('[role="alert"]')?.textContent?.trim()).toBe('Your session has expired. Please sign in again.');
  });

  it('sends a participant whose profile is not complete to complete it', () => {
    const card = render({ authenticated: true, name: 'Carol', linked: false });
    const link = card.querySelector<HTMLAnchorElement>('a[href="/me/complete"]');
    expect(link?.textContent).toBe('Complete your profile to book');
    expect(card.querySelector('button')).toBeNull();
  });

  it('offers no action once the session has started', () => {
    fixture = TestBed.createComponent(SessionActions);
    fixture.componentRef.setInput('session', { ...session, participantBooking: 'DONE' });
    fixture.componentRef.setInput('me', alice);
    fixture.componentRef.setInput('started', true);
    fixture.detectChanges();
    const element = fixture.nativeElement as HTMLElement;
    expect(element.querySelector('.mine')?.textContent).toBe("You're booked");
    expect(element.querySelector('.hint')?.textContent).toBe('Started');
    expect(element.querySelector('button')).toBeNull();
  });
});
