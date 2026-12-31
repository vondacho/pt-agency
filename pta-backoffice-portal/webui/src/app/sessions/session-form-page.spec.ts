import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';

import { configure } from '../i18n/i18n';
import { SessionFormPage } from './session-form-page';

const settle = async () => { for (let i = 0; i < 3; i++) await new Promise(r => setTimeout(r)); };

describe('SessionFormPage', () => {
  let http: HttpTestingController;

  beforeEach(() => {
    configure(null, 'en');
    TestBed.configureTestingModule({ providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()] });
    http = TestBed.inject(HttpTestingController);
  });
  afterEach(() => vi.restoreAllMocks());

  /** The page of the session (undefined: a new one), the lists answered. */
  async function open(id?: string, view?: object, instructors: object[] = []) {
    const fixture = TestBed.createComponent(SessionFormPage);
    if (id) fixture.componentRef.setInput('id', id);
    const show = async () => { await settle(); fixture.detectChanges(); };
    fixture.detectChanges();
    await show();
    http.match(r => r.url === '/api/articles').forEach(r => r.flush([{ id: 'a1', name: 'Yoga', description: '', validFrom: '2026-01-01', profile: ['SESSION', 'COURSE'], grants: [], onSale: true }]));
    http.match('/api/instructors').forEach(r => r.flush(instructors));
    http.match('/api/venues').forEach(r => r.flush([{ id: 'v1', name: 'Studio' }]));
    if (id) http.match(`/api/sessions/${id}`).forEach(r => r.flush(view!));
    await show();
    const page = fixture.nativeElement as HTMLElement;
    const set = async (selector: string, value: string) => {
      const input = page.querySelector(selector) as HTMLInputElement;
      input.value = value;
      input.dispatchEvent(new Event('input'));
      input.dispatchEvent(new Event('change'));
      await show();
    };
    const click = async (selector: string) => { (page.querySelector(selector) as HTMLElement).click(); await show(); };
    return { page, set, click, show };
  }

  it('schedules a session every week at a venue, but on the days unticked', async () => {
    const { page, set, click } = await open();
    await set('[formControlName=articleId]', 'a1');
    await set('[formControlName=title]', 'Yoga');
    await set('[formControlName=day]', '2027-01-06'); // a Wednesday
    await set('[formControlName=venueId]', 'v1');
    await click('[name=repeat]');
    await set('[name=count]', '3');
    const dates = () => [...page.querySelectorAll<HTMLInputElement>('[data-group=dates] input')].map(i => i.value);
    expect(dates()).toEqual(['2027-01-06', '2027-01-13', '2027-01-20']);
    await click('[data-group=dates] input[value="2027-01-13"]');
    expect(page.querySelector('button[type=submit]')?.textContent).toContain('Schedule 2 sessions');

    await click('button[type=submit]');
    const { body } = http.expectOne(r => r.method === 'POST' && r.url === '/api/sessions/series').request;
    expect(body).toMatchObject({ articleId: 'a1', title: 'Yoga', venueId: 'v1', location: null, days: ['2027-01-06', '2027-01-20'] });
  });

  it('refuses a session without a venue or a location, and a repetition without a day', async () => {
    const { page, set, click } = await open();
    await set('[formControlName=articleId]', 'a1');
    await set('[formControlName=title]', 'Yoga');
    await click('button[type=submit]');
    expect(page.querySelector('[role=alert]')?.textContent).toContain('a venue or location');
    await set('[formControlName=location]', 'The park');
    await click('[name=repeat]');
    await set('[name=count]', '0');
    await click('button[type=submit]');
    expect(page.querySelector('[role=alert]')?.textContent).toContain('at least one day');
    http.expectNone(r => r.method === 'POST');
  });

  const view = {
    session: { id: 's1', title: 'Yoga', day: '2027-01-06', start: '18:00:00', stop: '19:00:00', location: 'Studio', bookedSeats: 0, waitlisted: 0, series: 'x' },
    articleId: 'a1', venueId: 'v1', venueName: 'Studio', bookings: [],
    following: [{ id: 's2', day: '2027-01-13', booked: 1 }, { id: 's3', day: '2027-01-20', booked: 2 }],
  };

  it('changes a session of a series alone, unless the following ones are asked for', async () => {
    const { page, click } = await open('s1', view);
    expect((page.querySelector('[formControlName=location]') as HTMLInputElement).value).toBe('');
    await click('button[type=submit]');
    const alone = http.expectOne(r => r.method === 'PUT');
    expect(alone.request.params.get('following')).toBe('false');
    alone.flush(view.session);
    await settle();
    http.match('/api/sessions/s1').forEach(r => r.flush(view));
    await settle();

    await click('[name=scope][value=following]');
    await click('button[type=submit]');
    expect(http.expectOne(r => r.method === 'PUT').request.params.get('following')).toBe('true');
  });

  // jsdom knows the element, not how it opens
  beforeEach(() => {
    HTMLDialogElement.prototype.showModal = function () { this.open = true; };
    HTMLDialogElement.prototype.close = function () { this.open = false; this.dispatchEvent(new Event('close')); };
  });
  const booked = {
    ...view, following: [], bookings: [
      { participantId: 'c1', participantName: 'Alice Martin', status: 'DONE' }, { participantId: 'c2', participantName: 'Nora Fischer', status: 'WAITING', position: 1, unreachable: true }],
  };

  it('says how many sessions and bookings go when cancelling the following ones, and sends the word', async () => {
    const { page, set, click } = await open('s1', view);
    await click('[name=scope][value=following]');
    await click('form button.is-danger');
    const question = page.querySelector('dialog')!;
    expect(question.open).toBe(true);
    expect(question.textContent).toContain('these 3 sessions');
    expect(question.textContent).toContain('3 bookings');
    await set('dialog textarea', ' Sorry! ');
    await click('dialog button.is-danger');
    const { request } = http.expectOne(r => r.url === '/api/sessions/s1/cancellation');
    expect(request.params.get('following')).toBe('true');
    expect(request.body).toEqual({ word: 'Sorry!' });
  });

  it('asks nothing of clients when nobody booked, and cancels nothing until told so', async () => {
    const { page, click } = await open('s1', { ...view, following: [] });
    await click('form button.is-danger');
    expect(page.querySelector('dialog textarea')).toBeNull();
    await click('dialog .actions button:last-child');
    expect(page.querySelector('dialog')!.open).toBe(false);
    http.expectNone(r => r.method === 'POST');
  });

  it('tells the clients of a session which moves, naming who is to be called', async () => {
    const { page, set, click, show } = await open('s1', booked);
    await set('[formControlName=start]', '17:00');
    await click('form button[type=submit]');
    const question = page.querySelector('dialog')!;
    expect(question.open).toBe(true);
    expect(question.textContent).toContain('2 bookings.');
    expect(question.textContent).toContain('No e-mail address: Nora Fischer.');
    http.expectNone(r => r.method === 'PUT');
    await set('dialog textarea', 'See www.example.com');
    await click('dialog button.is-primary');
    http.expectOne(r => r.method === 'PUT').flush({ code: 'WordInvalid' }, { status: 400, statusText: 'Bad Request' });
    await show();
    // still open, to correct it
    expect(question.open).toBe(true);
    expect(question.querySelector('[role=alert]')!.textContent).toContain('holds a link');
    await set('dialog textarea', 'See you');
    await click('dialog button.is-primary');
    const saved = http.expectOne(r => r.method === 'PUT');
    expect(saved.request.body).toMatchObject({ start: '17:00:00', word: 'See you' });
    saved.flush(booked.session);
    await show();
    expect(question.open).toBe(false);
  });

  it('asks nothing for a change the clients need not know', async () => {
    const { page, set, click } = await open('s1', booked);
    await set('[formControlName=note]', 'Bring a towel');
    await click('form button[type=submit]');
    expect(page.querySelector('dialog')!.open).toBe(false);
    expect(http.expectOne(r => r.method === 'PUT').request.body.word).toBeUndefined();
  });

  it('tells nobody of a session which has started', async () => {
    const { page, click } = await open('s1', { ...booked, session: { ...booked.session, day: '2026-01-06' } });
    await click('form button.is-danger');
    expect(page.querySelector('dialog')!.textContent).toContain('nobody is told');
    expect(page.querySelector('dialog textarea')).toBeNull();
  });

  describe('of a personal training', () => {
    beforeEach(() => {
      HTMLDialogElement.prototype.showModal = function () { this.open = true; };
      HTMLDialogElement.prototype.close = function () { this.open = false; this.dispatchEvent(new Event('close')); };
    });
    const training = { ...booked, session: { ...booked.session, title: 'Personal training', series: undefined, location: 'Rue du Lac 3, 1003', format: 'HOME', people: 2, client: 'c1', clientName: 'Nora Fischer' } };
    const fields = (page: HTMLElement) => [...page.querySelectorAll('form [formControlName]')].map(e => e.getAttribute('formControlName'));

    it('changes only when, with whom and the note', async () => {
      const { page } = await open('s1', training);
      expect(fields(page)).toEqual(['day', 'start', 'stop', 'instructorId', 'note']);
      expect(page.querySelector('dl.facts')?.textContent).toMatch(/Nora Fischer.*At home.*Rue du Lac 3, 1003.*2/s);
    });

    it('tells the client who leads it now', async () => {
      const { page, set, click } = await open('s1', training, [{ id: 'i9', name: 'Sofia Weber' }]);
      await set('[formControlName=instructorId]', 'i9');
      await click('form button[type=submit]');
      expect(page.querySelector('dialog')!.open).toBe(true);
      expect(page.querySelector('dialog h2')!.textContent).toContain('another instructor');
      await click('dialog button.is-primary');
      expect(http.expectOne(r => r.method === 'PUT').request.body).toMatchObject({ instructorId: 'i9' });
    });

    it('changes nothing while its client is paying', async () => {
      const { page } = await open('s1', { ...training, bookings: [], session: { ...training.session, heldUntil: '2027-01-06T09:15:00Z' } });
      expect(page.querySelector('form')).toBeNull();
      expect(page.querySelector('[role=status]')?.textContent).toContain('The client is paying for it');
    });
  });
});
