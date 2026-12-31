import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';

import { monthWeeks } from '@pta/webui-kit/calendar';
import { addDays, startOfWeek, today } from '@pta/webui-kit/dates';
import { SessionsPage } from './sessions-page';
import { Session, SessionsService } from './sessions.service';

const settle = async () => { for (let i = 0; i < 5; i++) await new Promise(r => setTimeout(r)); };

describe('SessionsPage', () => {
  let http: HttpTestingController;
  const monday = addDays(startOfWeek(today()), 7);
  const session = (overrides: Partial<Session>): Session => ({
    id: 'a', title: 'Zumba', day: monday, start: '18:00:00', stop: '19:00:00', location: 'Studio', minSeats: 3, maxSeats: 20,
    bookedSeats: 5, availableSeats: 15, waitlisted: 0, confirmed: true, instructor: 'Marco Rossi', ...overrides,
  });
  const week = [session({}), session({ id: 'b', title: 'HIIT', start: '07:00:00', stop: '08:00:00', bookedSeats: 1, confirmed: false, instructor: undefined })];

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()] });
    http = TestBed.inject(HttpTestingController);
  });

  async function shown(params: Record<string, string>, sessions: Session[] = week) {
    const fixture = TestBed.createComponent(SessionsPage);
    for (const [name, value] of Object.entries(params)) fixture.componentRef.setInput(name, value);
    fixture.detectChanges();
    await settle();
    const request = http.expectOne(r => r.url === '/api/sessions');
    request.flush(sessions);
    await settle();
    fixture.detectChanges();
    return { page: fixture.nativeElement as HTMLElement, from: request.request.params.get('from'), to: request.request.params.get('to') };
  }

  it('shows the week on a time grid, marking what needs an instructor', async () => {
    const { page, from, to } = await shown({ date: addDays(monday, 2) });
    expect([from, to]).toEqual([monday, addDays(monday, 6)]);
    const [early, evening] = page.querySelectorAll<HTMLElement>('pta-week-view .column:nth-of-type(1) .block');
    expect([early.style.top, evening.style.top]).toEqual(['0px', `${11 * 84}px`]);
    expect(early.classList).toContain('is-needs-more');
    expect(early.querySelector('.who')?.textContent).toBe('To assign');
    expect(evening.querySelector('.who')?.textContent).toBe('Marco Rossi');
    expect(page.querySelector('.segment.is-active')?.textContent).toBe('Week');
  });

  it('opens a session, and comes back to the same view', async () => {
    const { page } = await shown({ view: 'day', date: monday });
    const navigate = vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
    expect(page.querySelector('[data-session=a]')?.textContent).toContain('15 seats left');
    page.querySelector<HTMLButtonElement>('[data-session=a] .title-button')!.click();
    expect(navigate).toHaveBeenCalledWith(['/sessions', 'a']);
    expect(TestBed.inject(SessionsService).lastView()).toEqual({ view: 'day', date: monday });
  });

  it('shows the weeks of a month, past ones too', async () => {
    const { page, from } = await shown({ view: 'month', date: '2026-02-10' }, [1, 2, 3, 4, 5].map(n => session({ id: `${n}`, day: '2026-02-10' })));
    expect(from).toBe(monthWeeks('2026-02-10')[0][0]);
    expect(page.querySelectorAll('.session').length).toBe(3);
    expect(page.querySelector('.more')?.textContent).toBe('+2 more');
    expect(page.querySelector('.step a')?.getAttribute('href')).toContain('date=2026-01-10');
  });

  it('leads to the list of the sessions without an instructor', async () => {
    const { page } = await shown({ date: monday });
    const navigate = vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
    page.querySelector<HTMLButtonElement>('.to-assign')!.click();
    expect(navigate).toHaveBeenCalledWith(['/sessions'], { queryParams: { view: 'list', date: monday } });
  });

  it('shows the classes, the personal trainings, or both, and keeps the choice', async () => {
    const training = session({ id: 'c', title: 'Personal training', format: 'HOME', people: 2, location: '', client: 'c1', clientName: 'Nora Fischer' });
    const titles = (page: HTMLElement) => [...page.querySelectorAll('pta-week-view .block')].map(b => b.getAttribute('aria-label') ?? b.textContent);
    const both = (await shown({ date: monday }, [...week, training])).page;
    expect(titles(both).length).toBe(3);
    expect(both.querySelector('.block.is-training')?.textContent).toMatch(/Nora Fischer/);
    expect(both.querySelector('.block.is-training')?.textContent).toMatch(/1:2/);
    expect([...both.querySelectorAll('[data-group=show] a')].map(a => a.getAttribute('href')?.match(/show=\w+/)?.[0])).toEqual([undefined, 'show=classes', 'show=trainings']);

    const only = (await shown({ date: monday, show: 'trainings' }, [...week, training])).page;
    expect(titles(only).length).toBe(1);
    expect(only.querySelector('.to-assign')).toBeNull();
    expect(only.querySelector('.step a')?.getAttribute('href')).toContain('show=trainings');
    expect(TestBed.inject(SessionsService).lastView()).toEqual({ date: monday, show: 'trainings' });

    expect(titles((await shown({ date: monday, show: 'classes' }, [...week, training])).page).length).toBe(2);
  });
});
