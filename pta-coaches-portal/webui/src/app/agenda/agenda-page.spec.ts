import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';

import { plusDays, today } from '../api';
import { Agenda } from './agenda.service';
import { AgendaPage } from './agenda-page';

describe('AgendaPage', () => {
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

  async function render(answer: Agenda = agenda(today())) {
    const fixture = TestBed.createComponent(AgendaPage);
    fixture.detectChanges();
    http.expectOne(r => r.url === '/api/agenda' && r.params.get('day') === today()).flush(answer);
    await fixture.whenStable();
    fixture.detectChanges();
    return fixture;
  }

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])] });
    http = TestBed.inject(HttpTestingController);
  });

  it("shows today's sessions in order, with who comes and how to reach them", async () => {
    const page = (await render()).nativeElement as HTMLElement;
    expect(page.querySelector('h1')?.textContent).toBe('Today');
    const sessions = [...page.querySelectorAll('li.session')];
    expect(sessions.map(s => s.querySelector('h2')?.textContent)).toEqual(['Zumba Gold', 'Personal training']);
    const rows = [...sessions[0].querySelectorAll('tbody tr')];
    expect(rows[0].textContent).toContain('Camille Roux');
    expect(rows[0].textContent).toContain('Pass, to confirm');
    expect(rows[0].querySelector('a[href^="tel:"]')?.getAttribute('href')).toBe('tel:+41 79 000 00 01');
    expect(rows[0].textContent).toContain('Knee: no jumps');
    expect(rows[1].textContent).toContain('Unknown participant');
    expect(rows[1].textContent).toContain('Waiting list');
    expect(sessions[0].textContent).toContain('2 / 15');
    expect(sessions[1].textContent).toContain('Online · Lausanne');
    expect(sessions[1].querySelector('a[href="https://meet.example/x"]')).not.toBeNull();
    expect(sessions[1].textContent).toContain('Nobody booked yet.');
  });

  it('goes to the next day', async () => {
    const fixture = await render();
    const next = [...(fixture.nativeElement as HTMLElement).querySelectorAll('button')].find(b => b.textContent?.includes('Next day'))!;
    next.click();
    fixture.detectChanges();
    http.expectOne(r => r.url === '/api/agenda' && r.params.get('day') === plusDays(today(), 1))
      .flush({ ...agenda(plusDays(today(), 1)), sessions: [] });
    await fixture.whenStable();
    fixture.detectChanges();
    expect((fixture.nativeElement as HTMLElement).querySelector('.empty')?.textContent).toBe('No session this day.');
  });
  it('tells who came to a session that has started, and telling the same again clears it', async () => {
    const fixture = await render();
    const page = fixture.nativeElement as HTMLElement;
    const [started, later] = [...page.querySelectorAll('li.session')];
    // only the started session asks, and only for who had a seat
    expect(later.querySelector('.toggle')).toBeNull();
    const rows = [...started.querySelectorAll('tbody tr')];
    expect(rows[1].querySelector('.toggle')).toBeNull();
    expect(started.querySelector('.attendance-summary')?.textContent).toBe('0 came · 1 no-show');
    const came = [...rows[0].querySelectorAll('button')].find(b => b.textContent === 'Came')!;
    expect(rows[0].querySelector('button.is-on')?.textContent).toBe('No-show');

    came.click();
    const put = http.expectOne('/api/agenda/sessions/s1/participants/p1/attendance');
    expect(put.request.method).toBe('PUT');
    expect(put.request.body).toEqual({ attendance: 'ATTENDED' });
    put.flush({ attendance: 'ATTENDED' });
    await fixture.whenStable();
    fixture.detectChanges();
    expect(rows[0].querySelector('button.is-on')?.textContent).toBe('Came');
    expect(started.querySelector('.attendance-summary')?.textContent).toBe('1 came · 0 no-show');

    came.click();
    const clear = http.expectOne('/api/agenda/sessions/s1/participants/p1/attendance');
    expect(clear.request.body).toEqual({ attendance: null });
    clear.flush({});
    await fixture.whenStable();
    fixture.detectChanges();
    expect(rows[0].querySelector('button.is-on')).toBeNull();
    expect(started.querySelector('.attendance-summary')?.textContent).toBe('0 came · 0 no-show · 1 to tell');
  });

  it('says why it could not tell', async () => {
    const fixture = await render();
    const page = fixture.nativeElement as HTMLElement;
    [...page.querySelectorAll('button')].find(b => b.textContent === 'Came')!.click();
    http.expectOne('/api/agenda/sessions/s1/participants/p1/attendance')
      .flush({ detail: 'Session has not started yet: who came is told once it has.' }, { status: 422, statusText: 'Unprocessable' });
    await fixture.whenStable();
    fixture.detectChanges();
    expect(page.querySelector('.message')?.textContent).toContain('has not started yet');
  });
  it('says whose each session is when the day spans several businesses, and tells who came to that business', async () => {
    const day = agenda(today());
    const luisa = { id: 'luisa-castaneda', name: 'Luisa Castañeda' };
    const francois = { id: 'francois-marques', name: 'François Marques' };
    const fixture = await render({
      ...day, businesses: [luisa, francois],
      sessions: [{ ...day.sessions[0], business: francois }, { ...day.sessions[1], business: luisa }],
    });
    const page = fixture.nativeElement as HTMLElement;
    expect([...page.querySelectorAll('.badge.business')].map(b => b.textContent)).toEqual(['François Marques', 'Luisa Castañeda']);

    [...page.querySelectorAll('button')].find(b => b.textContent === 'Came')!.click();
    const put = http.expectOne(r => r.url === '/api/agenda/sessions/s1/participants/p1/attendance');
    expect(put.request.params.get('business')).toBe('francois-marques');
    put.flush({ attendance: 'ATTENDED' });
  });

  it('names no business when the day is one business\'s', async () => {
    const page = (await render()).nativeElement as HTMLElement;
    expect(page.querySelector('.badge.business')).toBeNull();
  });
});
