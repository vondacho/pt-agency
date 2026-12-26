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
  async function open(id?: string, view?: object) {
    const fixture = TestBed.createComponent(SessionFormPage);
    if (id) fixture.componentRef.setInput('id', id);
    const show = async () => { await settle(); fixture.detectChanges(); };
    fixture.detectChanges();
    await show();
    http.match(r => r.url === '/api/articles').forEach(r => r.flush([{ id: 'a1', name: 'Yoga', description: '', validFrom: '2026-01-01', profile: ['SESSION', 'COURSE'], grants: [], onSale: true }]));
    http.match('/api/instructors').forEach(r => r.flush([]));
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
    const { body } = http.expectOne({ method: 'POST', url: '/api/sessions/series' }).request;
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
    http.expectNone('/api/sessions');
    http.expectNone('/api/sessions/series');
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

  it('says how many sessions and bookings go when cancelling the following ones', async () => {
    const { click } = await open('s1', view);
    const question = vi.spyOn(window, 'confirm').mockReturnValue(true);
    await click('[name=scope][value=following]');
    await click('button.is-danger');
    expect(question.mock.calls[0][0]).toContain('these 3 sessions');
    expect(question.mock.calls[0][0]).toContain('3');
    expect(http.expectOne(r => r.method === 'DELETE').request.params.get('following')).toBe('true');
  });
});
