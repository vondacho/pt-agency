import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';

import { mondayOf, plusDays, today } from '../api';
import { SessionsPage } from './sessions-page';

/** A few turns of the event loop: the resource loads. */
const settle = async () => { for (let i = 0; i < 5; i++) await new Promise(r => setTimeout(r)); };

describe('SessionsPage', () => {
  let http: HttpTestingController;
  const monday = mondayOf(today());

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()] });
    http = TestBed.inject(HttpTestingController);
  });

  const session = (id: string, day: string, start: string, booked: number, max: number | null, confirmed: boolean) => ({
    id, title: 'HIIT ' + id, day, start, stop: '19:00:00', location: 'Studio B', minSeats: 2, maxSeats: max,
    bookedSeats: booked, waitlisted: id === 's1' ? 1 : 0, confirmed, instructor: 'Marco Rossi',
  });

  it("lists this week's sessions by day, with their seats and status", async () => {
    const fixture = TestBed.createComponent(SessionsPage);
    fixture.detectChanges();
    await settle();
    const request = http.expectOne(r => r.url === '/api/sessions');
    expect(request.request.params.get('from')).toBe(monday);
    expect(request.request.params.get('to')).toBe(plusDays(monday, 6));
    request.flush([
      session('s1', monday, '18:00:00', 5, 5, true),
      session('s2', monday, '19:00:00', 1, null, false),
      session('s3', plusDays(monday, 2), '07:00:00', 0, 1, false),
    ]);
    await settle();
    fixture.detectChanges();
    const rows = [...(fixture.nativeElement as HTMLElement).querySelectorAll('tbody tr')];
    expect(rows.length).toBe(3);
    expect(rows[0].textContent).toContain('5 / 5');
    expect(rows[0].textContent).toContain('+1 waiting');
    expect(rows[1].querySelector('td')?.textContent?.trim()).toBe(''); // same day: shown once
    expect(rows[1].textContent).toContain('1 booked');
    expect(rows[1].textContent).toContain('Minimum 2 not reached');
  });

  it('moves to the next week', async () => {
    const fixture = TestBed.createComponent(SessionsPage);
    fixture.detectChanges();
    await settle();
    http.expectOne(r => r.url === '/api/sessions').flush([]);
    await settle();
    fixture.detectChanges();
    const buttons = [...(fixture.nativeElement as HTMLElement).querySelectorAll<HTMLButtonElement>('.page-head button')];
    buttons[2].click();
    fixture.detectChanges();
    await settle();
    const next = http.expectOne(r => r.url === '/api/sessions');
    expect(next.request.params.get('from')).toBe(plusDays(monday, 7));
    next.flush([]);
  });
});
