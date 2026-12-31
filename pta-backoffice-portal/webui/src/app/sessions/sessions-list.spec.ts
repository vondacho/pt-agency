import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';

import { mondayOf, plusDays, today } from '../api';
import { SessionsPage } from './sessions-page';

/** A few turns of the event loop: the resource loads. */
const settle = async () => { for (let i = 0; i < 5; i++) await new Promise(r => setTimeout(r)); };

describe('SessionsPage, as a list', () => {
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
    fixture.componentRef.setInput('view', 'list');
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

  it('marks the sessions that will lack equipment', async () => {
    const fixture = TestBed.createComponent(SessionsPage);
    fixture.componentRef.setInput('view', 'list');
    fixture.detectChanges();
    await settle();
    http.expectOne(r => r.url === '/api/sessions').flush([session('s1', monday, '18:00:00', 5, 5, true), session('s2', monday, '19:00:00', 5, 5, true)]);
    const asked = http.expectOne(r => r.url === '/api/equipment-shortages');
    expect(asked.request.params.get('to')).toBe(plusDays(monday, 6));
    asked.flush([{ session: 's2', name: 'Mats', missing: 3 }, { session: 's2', name: 'Bands', missing: 1 }]);
    await settle();
    fixture.detectChanges();
    const rows = [...(fixture.nativeElement as HTMLElement).querySelectorAll('tbody tr')].map(r => r.textContent);
    expect(rows[0]).not.toContain('short');
    expect(rows[1]).toContain('Equipment short: Mats: 3, Bands: 1');
  });

  describe('without an instructor', () => {
    const lonely = { ...session('s2', monday, '18:00:00', 0, 5, false), instructor: undefined, series: 'x' };

    async function open(second: object = lonely) {
      const fixture = TestBed.createComponent(SessionsPage);
    fixture.componentRef.setInput('view', 'list');
      const show = async () => { await settle(); fixture.detectChanges(); };
      fixture.detectChanges();
      await show();
      http.expectOne(r => r.url === '/api/sessions').flush([session('s1', monday, '07:00:00', 5, 5, true), second]);
      http.match('/api/instructors').forEach(r => r.flush([{ id: 'i1', name: 'Marco Rossi' }]));
      await show();
      const page = fixture.nativeElement as HTMLElement;
      const choose = async () => {
        const select = page.querySelector('td.assign select') as HTMLSelectElement;
        select.value = 'i1';
        select.dispatchEvent(new Event('change'));
        await show();
        return [...page.querySelectorAll<HTMLButtonElement>('td.assign button')];
      };
      return { page, show, choose };
    }
    afterEach(() => vi.restoreAllMocks());

    it('are marked and can be shown alone', async () => {
      const { page, show } = await open();
      expect(page.querySelectorAll('td.assign').length).toBe(1);
      (page.querySelector('[name=toAssign]') as HTMLInputElement).click();
      await show();
      expect([...page.querySelectorAll('tbody tr')].map(r => r.querySelector('a')?.textContent)).toEqual(['HIIT s2']);
    });

    it('are proposed those free then, the best one first, with why', async () => {
      const { page, show } = await open();
      http.expectOne(r => r.url === '/api/sessions/proposals').flush([{ session: 's2', candidates: [
        { id: 'i2', name: 'Léa', rating: 5, sessions: 1 }, { id: 'i3', name: 'Tom', rating: null, sessions: 0 }] }]);
      await show();
      const groups = [...page.querySelectorAll('td.assign optgroup')].map(g => [...g.querySelectorAll('option')].map(o => o.textContent));
      expect(groups).toEqual([['Léa (5/5, 1 session that week)', 'Tom (not rated, 0 sessions that week)'], ['Marco Rossi']]);

      const proposal = page.querySelector<HTMLButtonElement>('td.assign .proposal')!;
      expect(proposal.textContent).toContain('Proposed: Léa');
      proposal.click();
      await show();
      expect((page.querySelector('td.assign select') as HTMLSelectElement).value).toBe('i2');
      http.expectNone(r => r.method === 'PUT'); // not saved before staff confirm
      page.querySelector<HTMLButtonElement>('td.assign .row-actions button')!.click();
      expect(http.expectOne(r => r.method === 'PUT').request.body).toEqual({ instructorId: 'i2' });
    });

    it('are given one, the following ones too', async () => {
      const { page, show, choose } = await open();
      const [, following] = await choose();
      http.expectNone(r => r.method === 'PUT'); // choosing alone saves nothing
      following.click();
      const put = http.expectOne('/api/sessions/s2/instructor?following=true&evenIfBusy=false');
      expect(put.request.body).toEqual({ instructorId: 'i1' });
      put.flush([lonely, lonely]);
      await show();
      expect(page.querySelector('[role=status]')?.textContent).toContain('2 sessions');
      http.expectOne(r => r.url === '/api/sessions'); // the week again
    });

    it('of a client are given one with a word to them', async () => {
      // jsdom has no dialogs
      HTMLDialogElement.prototype.showModal = function () { this.open = true; };
      HTMLDialogElement.prototype.close = function () { this.open = false; this.dispatchEvent(new Event('close')); };
      const { page, show, choose } = await open({ ...lonely, day: plusDays(today(), 1), title: 'Personal training', series: undefined, format: 'HOME', people: 1, client: 'c1', clientName: 'Nora Fischer' });
      expect(page.querySelector('tbody')?.textContent).toMatch(/Nora Fischer.*At home.*1:1.*Personal training/s);
      await choose();
      page.querySelector<HTMLButtonElement>('td.assign .row-actions button')!.click();
      await show();
      http.expectNone(r => r.method === 'PUT');
      const question = page.querySelector('dialog')!;
      expect(question.open).toBe(true);
      expect(question.textContent).toContain('Nora Fischer is told by e-mail that Marco Rossi leads it now.');
      const word = question.querySelector('textarea')!;
      word.value = 'Sorry!';
      word.dispatchEvent(new Event('input'));
      question.querySelector<HTMLButtonElement>('.is-primary')!.click();
      const put = http.expectOne(r => r.method === 'PUT');
      expect(put.request.body).toEqual({ instructorId: 'i1', word: 'Sorry!' });
      put.flush([lonely]);
      await show();
      expect(question.open).toBe(false);
    });

    it('while their client pays wait for no one', async () => {
      const { page } = await open({ ...lonely, format: 'REMOTE', people: 1, heldUntil: '2027-01-06T09:15:00Z' });
      expect(page.querySelectorAll('td.assign').length).toBe(0);
      expect(page.querySelectorAll('tbody tr')[1].textContent).toContain('Being paid, until');
    });

    it('are given a busy one only when staff insist', async () => {
      const { page, show, choose } = await open();
      const busy = { code: 'InstructorBusy', detail: 'Busy', clashes: [{ id: 'z', title: 'Yoga', day: monday, start: '18:00', stop: '19:00' }] };
      const ask = vi.spyOn(window, 'confirm').mockReturnValueOnce(false).mockReturnValueOnce(true);
      const url = (even: boolean) => `/api/sessions/s2/instructor?following=false&evenIfBusy=${even}`;
      const [once] = await choose();
      once.click();
      http.expectOne(url(false)).flush(busy, { status: 409, statusText: 'Conflict' });
      await show();
      expect(ask.mock.calls[0][0]).toContain('Yoga');
      http.expectNone(url(true));
      expect(page.querySelector('[role=alert]')).toBeNull();

      page.querySelector<HTMLButtonElement>('td.assign button')!.click();
      http.expectOne(url(false)).flush(busy, { status: 409, statusText: 'Conflict' });
      await show();
      http.expectOne(url(true)).flush([lonely]);
      await show();
      expect(page.querySelector('[role=status]')?.textContent).toContain('Marco Rossi leads');
    });
  });
});
