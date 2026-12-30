import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { Component } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';

import { mondayOf, plusDays, today } from '../api';
import { Calendar, CalendarSession } from './agenda.service';
import { AgendaPage } from './agenda-page';

@Component({ template: '' })
class Blank {}

describe('AgendaPage', () => {
  let http: HttpTestingController;

  const slot = (day: string, id: string, title: string, start: string, more: Partial<CalendarSession> = {}): CalendarSession => ({
    id, day, title, start, stop: start.replace(/^(\d\d)/, h => String(Number(h) + 1).padStart(2, '0')), location: 'Salle de danse',
    minSeats: 3, maxSeats: 15, bookedSeats: 4, waitlisted: 0, confirmed: true, ...more,
  });
  const answer = (from: string, to: string, sessions: CalendarSession[], more: Partial<Calendar> = {}): Calendar => ({ from, to, sessions, ...more });
  const calendar = (from: string, to: string) =>
    http.expectOne(r => r.url === '/api/agenda/calendar' && r.params.get('from') === from && r.params.get('to') === to);

  /** The agenda's day view (the default), today's sessions answered with {@code sessions}. */
  async function render(sessions: CalendarSession[] = [], more: Partial<Calendar> = {}) {
    const fixture = TestBed.createComponent(AgendaPage);
    fixture.detectChanges();
    calendar(today(), today()).flush(answer(today(), today(), sessions, more));
    await fixture.whenStable();
    fixture.detectChanges();
    return fixture;
  }
  const settle = async (fixture: { whenStable(): Promise<unknown>; detectChanges(): void }) => {
    await fixture.whenStable();
    fixture.detectChanges();
  };
  const click = (page: HTMLElement, text: string) =>
    [...page.querySelectorAll('button')].find(b => b.textContent?.trim() === text)!.click();

  beforeEach(() => {
    localStorage.clear();
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([{ path: 'agenda/:day/:session', component: Blank }])],
    });
    http = TestBed.inject(HttpTestingController);
  });

  it("shows today's sessions as the back office's table: time, session, place, seats, status", async () => {
    const page = (await render([
      slot(today(), 's1', 'Zumba Gold', '10:00:00', { bookedSeats: 2, waitlisted: 1, confirmed: false }),
      slot(today(), 's2', 'Personal training', '14:00:00', { location: 'Lausanne', format: 'REMOTE', people: 1, bookedSeats: 1, maxSeats: null }),
    ])).nativeElement as HTMLElement;
    expect(page.querySelector('h1')?.textContent).toBe('Today');
    expect([...page.querySelectorAll('thead th')].map(th => th.textContent)).toEqual(['Time', 'Session', 'Location', 'Seats', 'Status']);
    const rows = [...page.querySelectorAll('tbody tr')];
    expect(rows.map(r => r.querySelector('a')?.textContent)).toEqual(['Zumba Gold', 'Personal training']);
    expect(rows[0].textContent).toContain('10:00–11:00');
    expect(rows[0].textContent).toContain('2 / 15');
    expect(rows[0].textContent).toContain('+1 waiting');
    expect(rows[0].textContent).toContain('Minimum 3 not reached');
    expect(rows[1].textContent).toContain('Online · Lausanne');
    expect(rows[1].textContent).toContain('One-to-one');
    // each title opens the session's page
    expect(rows[0].querySelector('a')?.getAttribute('href')).toBe(`/agenda/${today()}/s1`);
  });

  it('says once that a training is online', async () => {
    const page = (await render([
      slot(today(), 's1', 'Personal training', '14:00:00', { location: 'Online', format: 'REMOTE', people: 1 }),
      slot(today(), 's2', 'Personal training', '16:00:00', { location: 'Rue du Lac 3', format: 'HOME', people: 1 }),
    ])).nativeElement as HTMLElement;
    expect([...page.querySelectorAll('tbody tr')].map(r => r.querySelectorAll('td')[2].textContent)).toEqual(['Online', 'At home · Rue du Lac 3']);
  });

  it('opens a session from its row, in its business', async () => {
    const fixture = await render([slot(today(), 's1', 'Zumba Gold', '10:00:00', { business: { id: 'fabien-gerard', name: 'Fabien Gérard' } })],
      { businesses: [{ id: 'lucia-nunez', name: 'Lucia Núñez' }, { id: 'fabien-gerard', name: 'Fabien Gérard' }] });
    const page = fixture.nativeElement as HTMLElement;
    expect([...page.querySelectorAll('thead th')].map(th => th.textContent)).toContain('Business');
    (page.querySelector('tbody tr') as HTMLElement).click();
    await settle(fixture);
    expect(TestBed.inject(Router).url).toBe(`/agenda/${today()}/s1?business=fabien-gerard`);
  });

  it('goes to the next day', async () => {
    const fixture = await render();
    const page = fixture.nativeElement as HTMLElement;
    expect(page.querySelector('.empty')?.textContent).toBe('No session this day.');
    click(page, 'Next day ›');
    fixture.detectChanges();
    const next = plusDays(today(), 1);
    calendar(next, next).flush(answer(next, next, [slot(next, 's3', 'Yoga', '07:00:00')]));
    await settle(fixture);
    expect(page.querySelector('tbody tr')?.textContent).toContain('Yoga');
  });

  it('shows the week as the same table, its days grouped', async () => {
    const fixture = await render();
    const page = fixture.nativeElement as HTMLElement;
    click(page, 'Week');
    fixture.detectChanges();
    const from = mondayOf(today());
    calendar(from, plusDays(from, 6)).flush(answer(from, plusDays(from, 6), [
      slot(plusDays(from, 1), 'a', 'Zumba Gold', '10:00:00'), slot(plusDays(from, 1), 'b', 'HIIT', '18:00:00'),
      slot(plusDays(from, 4), 'c', 'Yoga', '07:00:00')]));
    await settle(fixture);
    expect([...page.querySelectorAll('thead th')].map(th => th.textContent)).toEqual(['Day', 'Time', 'Session', 'Location', 'Seats', 'Status']);
    const rows = [...page.querySelectorAll('tbody tr')];
    expect(rows.map(r => r.querySelector('a')?.textContent)).toEqual(['Zumba Gold', 'HIIT', 'Yoga']);
    // the day named on its first row only
    expect(rows.map(r => r.querySelector('td.day strong') != null)).toEqual([true, false, true]);
    // the view is kept for the next visit
    expect(localStorage.getItem('pta-agenda-view')).toBe('week');
  });

  it('goes to the next week, and says when one has no session', async () => {
    const fixture = await render();
    const page = fixture.nativeElement as HTMLElement;
    click(page, 'Week');
    fixture.detectChanges();
    const from = mondayOf(today());
    calendar(from, plusDays(from, 6)).flush(answer(from, plusDays(from, 6), []));
    await settle(fixture);
    expect(page.querySelector('.empty')?.textContent).toBe('No session this week.');
    click(page, 'Next week ›');
    fixture.detectChanges();
    calendar(plusDays(from, 7), plusDays(from, 13)).flush(answer(plusDays(from, 7), plusDays(from, 13), []));
    await settle(fixture);
    expect(([...page.querySelectorAll('button')].find(b => b.textContent?.trim() === 'This week') as HTMLButtonElement).disabled).toBe(false);
  });

  it('shows the month in its weeks, Monday to Sunday, a day opening its view', async () => {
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
    asked.flush(answer(from, to, ['a', 'b', 'c', 'd'].map((id, i) => slot(first, id, `Class ${id}`, `0${i + 6}:00:00`))));
    await settle(fixture);
    const cells = [...page.querySelectorAll('.month-day')];
    expect(cells.length % 7).toBe(0);
    const firstCell = cells.find(c => !c.classList.contains('is-outside')) as HTMLButtonElement;
    expect(firstCell.querySelector('.num')?.textContent).toBe('1');
    expect([...firstCell.querySelectorAll('.chip')].map(c => c.textContent?.trim())).toEqual(['06:00 Class a', '07:00 Class b', '08:00 Class c', '+1 more']);
    expect(firstCell.getAttribute('aria-label')).toContain('4 sessions');

    firstCell.click();
    fixture.detectChanges();
    calendar(first, first).flush(answer(first, first, []));
    await settle(fixture);
    expect(page.querySelector('[aria-pressed="true"]')?.textContent).toBe('Day');
  });
});
