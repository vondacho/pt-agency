import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';

import { mondayOf, plusDays, today } from '../api';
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
    localStorage.clear();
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
  const click = (page: HTMLElement, text: string) =>
    [...page.querySelectorAll('button')].find(b => b.textContent?.trim() === text)!.click();
  const settle = async (fixture: { whenStable(): Promise<unknown>; detectChanges(): void }) => {
    await fixture.whenStable();
    fixture.detectChanges();
  };
  const slot = (day: string, id: string, title: string, start: string) => ({
    id, day, title, start, stop: start.replace(/^(\d\d)/, h => String(Number(h) + 1).padStart(2, '0')), location: 'Salle',
    maxSeats: 15, bookedSeats: 4, waitlisted: 0, confirmed: true,
  });

  it('shows the week, day by day, and opens a day with who comes', async () => {
    const fixture = await render();
    const page = fixture.nativeElement as HTMLElement;
    click(page, 'Week');
    fixture.detectChanges();
    const from = mondayOf(today());
    const asked = http.expectOne(r => r.url === '/api/agenda/calendar');
    expect([asked.request.params.get('from'), asked.request.params.get('to')]).toEqual([from, plusDays(from, 6)]);
    asked.flush({ from, to: plusDays(from, 6), sessions: [
      slot(plusDays(from, 1), 'a', 'Zumba Gold', '10:00:00'), slot(plusDays(from, 1), 'b', 'HIIT', '18:00:00'),
      slot(plusDays(from, 4), 'c', 'Yoga', '07:00:00')] });
    await settle(fixture);
    const days = [...page.querySelectorAll('li.week-day')];
    expect(days).toHaveLength(7);
    expect(days.map(d => d.querySelectorAll('.slot').length)).toEqual([0, 2, 0, 0, 1, 0, 0]);
    expect(days[1].querySelector('.slot')?.textContent).toContain('10:00–11:00');
    expect(days[1].querySelector('.slot')?.textContent).toContain('4 / 15');
    expect(page.querySelector('.week-day.is-today')).not.toBeNull();
    // the view is kept for the next visit
    expect(localStorage.getItem('pta-agenda-view')).toBe('week');

    (days[4].querySelector('.slot') as HTMLButtonElement).click();
    fixture.detectChanges();
    http.expectOne(r => r.url === '/api/agenda' && r.params.get('day') === plusDays(from, 4)).flush({ ...agenda(plusDays(from, 4)), sessions: [] });
    await settle(fixture);
    expect(page.querySelector('.empty')?.textContent).toBe('No session this day.');
    expect(page.querySelector('[aria-pressed="true"]')?.textContent).toBe('Day');
  });

  it('goes to the next week', async () => {
    const fixture = await render();
    const page = fixture.nativeElement as HTMLElement;
    click(page, 'Week');
    fixture.detectChanges();
    const from = mondayOf(today());
    http.expectOne('/api/agenda/calendar?from=' + from + '&to=' + plusDays(from, 6)).flush({ from, to: plusDays(from, 6), sessions: [] });
    await settle(fixture);
    expect(page.querySelector('.empty')?.textContent).toBe('No session this week.');
    click(page, 'Next week ›');
    fixture.detectChanges();
    http.expectOne(r => r.url === '/api/agenda/calendar' && r.params.get('from') === plusDays(from, 7)).flush({ from: plusDays(from, 7), to: plusDays(from, 13), sessions: [] });
    await settle(fixture);
    expect(([...page.querySelectorAll('button')].find(b => b.textContent?.trim() === 'This week') as HTMLButtonElement).disabled).toBe(false);
  });

  it('shows the month in its weeks, Monday to Sunday, each day with its first sessions', async () => {
    const fixture = await render();
    const page = fixture.nativeElement as HTMLElement;
    click(page, 'Month');
    fixture.detectChanges();
    const first = today().slice(0, 8) + '01';
    const asked = http.expectOne(r => r.url === '/api/agenda/calendar');
    const from = asked.request.params.get('from')!;
    const to = asked.request.params.get('to')!;
    expect(from).toBe(mondayOf(first));
    expect(new Date(`${to}T12:00:00`).getDay()).toBe(0);
    asked.flush({ from, to, sessions: ['a', 'b', 'c', 'd'].map((id, i) => slot(first, id, `Class ${id}`, `0${i + 6}:00:00`)) });
    await settle(fixture);
    const cells = [...page.querySelectorAll('.month-day')];
    expect(cells.length % 7).toBe(0);
    expect(page.querySelectorAll('.month-weekday')).toHaveLength(7);
    const firstCell = cells.find(c => !c.classList.contains('is-outside'))!;
    expect(firstCell.querySelector('.num')?.textContent).toBe('1');
    expect([...firstCell.querySelectorAll('.chip')].map(c => c.textContent?.trim())).toEqual(['06:00 Class a', '07:00 Class b', '08:00 Class c', '+1 more']);
    expect(firstCell.getAttribute('aria-label')).toContain('4 sessions');
    expect(page.querySelector('h1')?.textContent).toMatch(/\d{4}/);
  });
});
