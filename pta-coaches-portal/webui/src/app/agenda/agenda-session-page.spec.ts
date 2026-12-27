import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';

import { today } from '../api';
import { Agenda } from './agenda.service';
import { mapLink } from './agenda-format';
import { AgendaSessionPage } from './agenda-session-page';

describe('AgendaSessionPage', () => {
  let http: HttpTestingController;

  const agenda = (day: string): Agenda => ({
    day,
    instructor: { id: 'i1', name: 'Léa Dubois' },
    sessions: [
      {
        id: 's1', title: 'Zumba Gold', start: '10:00:00', stop: '11:00:00', location: 'Salle de danse',
        minSeats: 3, maxSeats: 15, bookedSeats: 2, waitlisted: 1, confirmed: false, started: true,
        participants: [
          { id: 'p1', name: 'Camille Roux', status: 'PREBOOKED', attendance: 'NO_SHOW', phone: '+41 79 000 00 01', email: 'camille@example.ch', notes: 'Knee: no jumps' },
          { id: 'p2', name: null, status: 'WAITING' },
        ],
      },
      {
        id: 's2', title: 'Personal training', start: '14:00:00', stop: '15:00:00', location: 'Lausanne',
        bookedSeats: 1, waitlisted: 0, confirmed: true, started: false, format: 'REMOTE', people: 1, meetingUrl: 'https://meet.example/x',
        participants: [],
      },
    ],
  });

  /** The session's page, its day answered with {@code answer}. */
  async function open(session: string, answer: Agenda = agenda(today()), query = '') {
    const harness = await RouterTestingHarness.create();
    const navigation = harness.navigateByUrl(`/agenda/${today()}/${session}${query}`, AgendaSessionPage);
    await new Promise(r => setTimeout(r));
    http.expectOne(r => r.url === '/api/agenda' && r.params.get('day') === today()).flush(answer);
    await navigation;
    // the session's equipment, once the session shows
    for (let i = 0; i < 5; i++) {
      await new Promise(r => setTimeout(r));
      harness.detectChanges();
      http.match(r => r.url.endsWith('/equipment')).forEach(r => r.flush({ needed: [], kinds: [] }));
    }
    await harness.fixture.whenStable();
    harness.detectChanges();
    return harness;
  }

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting(),
        provideRouter([{ path: 'agenda/:day/:session', component: AgendaSessionPage }])],
    });
    http = TestBed.inject(HttpTestingController);
  });

  it("leads to the session's venue, on the business's own map when it has one", async () => {
    const day = agenda(today());
    day.sessions[0].venue = { name: 'Salle de danse', address: 'Rue 1, Lausanne', accessNotes: 'First floor', position: { latitude: 46.5, longitude: 6.6 } };
    const page = (await open('s1', day)).routeNativeElement!;
    const venue = page.querySelector('.venue')!;
    expect(venue.textContent).toContain('Rue 1, Lausanne');
    expect(venue.textContent).toContain('First floor');
    expect(venue.querySelector('a')?.getAttribute('href')).toBe('https://www.openstreetmap.org/?mlat=46.5&mlon=6.6#map=17/46.5/6.6');
    expect(mapLink({ ...day.sessions[0].venue, mapUrl: 'https://map.example/x' })).toBe('https://map.example/x');
    expect(mapLink({ name: 'Elsewhere' })).toBeNull();
  });

  it('says nothing of a venue for a remote session', async () => {
    expect((await open('s2')).routeNativeElement!.querySelector('.venue')).toBeNull();
  });

  it('shows who comes to the session and how to reach them', async () => {
    const page = (await open('s1')).routeNativeElement!;
    expect(page.querySelector('h1')?.textContent).toBe('Zumba Gold');
    expect(page.querySelector('.where')?.textContent).toContain('10:00–11:00');
    expect(page.querySelector('.facts-line')?.textContent).toContain('2 / 15');
    expect(page.querySelector('.facts-line')?.textContent).toContain('Minimum 3 not reached');
    const rows = [...page.querySelectorAll('tbody tr')];
    expect(rows[0].textContent).toContain('Camille Roux');
    expect(rows[0].textContent).toContain('Pass, to confirm');
    expect(rows[0].querySelector('a[href^="tel:"]')?.getAttribute('href')).toBe('tel:+41 79 000 00 01');
    expect(rows[0].textContent).toContain('Knee: no jumps');
    expect(rows[1].textContent).toContain('Unknown participant');
    expect(rows[1].textContent).toContain('Waiting list');
    // back to the agenda, on the session's day
    expect(page.querySelector('a.button')?.getAttribute('href')).toBe(`/agenda?date=${today()}`);
  });

  it('shows an appointment online, with its video room, nobody booked yet', async () => {
    const page = (await open('s2')).routeNativeElement!;
    expect(page.querySelector('.where')?.textContent).toContain('Online · Lausanne');
    expect(page.querySelector('a[href="https://meet.example/x"]')).not.toBeNull();
    expect(page.querySelector('.empty')?.textContent).toBe('Nobody booked yet.');
  });

  it('tells who came to a session that has started, and telling the same again clears it', async () => {
    const harness = await open('s1');
    const page = harness.routeNativeElement!;
    const rows = [...page.querySelectorAll('tbody tr')];
    // only for who had a seat
    expect(rows[1].querySelector('.toggle')).toBeNull();
    expect(page.querySelector('.attendance-summary')?.textContent).toBe('0 came · 1 no-show');
    const came = [...rows[0].querySelectorAll('button')].find(b => b.textContent === 'Came')!;
    expect(rows[0].querySelector('button.is-on')?.textContent).toBe('No-show');

    came.click();
    const put = http.expectOne('/api/agenda/sessions/s1/participants/p1/attendance');
    expect(put.request.method).toBe('PUT');
    expect(put.request.body).toEqual({ attendance: 'ATTENDED' });
    put.flush({ attendance: 'ATTENDED' });
    await harness.fixture.whenStable();
    harness.detectChanges();
    expect(rows[0].querySelector('button.is-on')?.textContent).toBe('Came');
    expect(page.querySelector('.attendance-summary')?.textContent).toBe('1 came · 0 no-show');

    came.click();
    const clear = http.expectOne('/api/agenda/sessions/s1/participants/p1/attendance');
    expect(clear.request.body).toEqual({ attendance: null });
    clear.flush({});
    await harness.fixture.whenStable();
    harness.detectChanges();
    expect(rows[0].querySelector('button.is-on')).toBeNull();
    expect(page.querySelector('.attendance-summary')?.textContent).toBe('0 came · 0 no-show · 1 to tell');
  });

  it('asks nothing of a session that has not started', async () => {
    const page = (await open('s2', { ...agenda(today()), sessions: [{ ...agenda(today()).sessions[1], participants: [{ id: 'p1', name: 'Camille Roux', status: 'DONE' }] }] })).routeNativeElement!;
    expect(page.querySelector('.toggle')).toBeNull();
    expect(page.querySelector('.attendance-summary')).toBeNull();
  });

  it('says why it could not tell', async () => {
    const harness = await open('s1');
    const page = harness.routeNativeElement!;
    [...page.querySelectorAll('button')].find(b => b.textContent === 'Came')!.click();
    http.expectOne('/api/agenda/sessions/s1/participants/p1/attendance')
      .flush({ detail: 'Session has not started yet: who came is told once it has.' }, { status: 422, statusText: 'Unprocessable' });
    await harness.fixture.whenStable();
    harness.detectChanges();
    expect(page.querySelector('.message')?.textContent).toContain('has not started yet');
  });

  it("names the session's business when the coach's agenda spans several, and tells who came to that business", async () => {
    const day = agenda(today());
    const luisa = { id: 'luisa-castaneda', name: 'Luisa Castañeda' };
    const francois = { id: 'francois-marques', name: 'François Marques' };
    const harness = await open('s1', {
      ...day, businesses: [luisa, francois],
      sessions: [{ ...day.sessions[0], business: francois }, { ...day.sessions[1], business: luisa }],
    }, '?business=francois-marques');
    const page = harness.routeNativeElement!;
    expect(page.querySelector('.badge.business')?.textContent).toBe('François Marques');

    [...page.querySelectorAll('button')].find(b => b.textContent === 'Came')!.click();
    const put = http.expectOne(r => r.url === '/api/agenda/sessions/s1/participants/p1/attendance');
    expect(put.request.params.get('business')).toBe('francois-marques');
    put.flush({ attendance: 'ATTENDED' });
  });

  it('says so when the session is not in the agenda', async () => {
    const page = (await open('elsewhere')).routeNativeElement!;
    expect(page.querySelector('.empty')?.textContent).toBe('This session is not in your agenda.');
  });
});
