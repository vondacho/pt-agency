import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';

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
        minSeats: 3, maxSeats: 15, bookedSeats: 2, waitlisted: 1, confirmed: false,
        participants: [
          { id: 'p1', name: 'Camille Roux', status: 'PREBOOKED', phone: '+41 79 000 00 01', email: 'camille@example.ch', notes: 'Knee: no jumps' },
          { id: 'p2', name: null, status: 'WAITING' },
        ],
      },
      {
        id: 's2', title: 'Personal training', start: '14:00:00', stop: '15:00:00', location: 'Lausanne',
        bookedSeats: 1, waitlisted: 0, confirmed: true, format: 'REMOTE', people: 1, meetingUrl: 'https://meet.example/x',
        participants: [],
      },
    ],
  });

  async function render() {
    const fixture = TestBed.createComponent(AgendaPage);
    fixture.detectChanges();
    http.expectOne(r => r.url === '/api/agenda' && r.params.get('day') === today()).flush(agenda(today()));
    await fixture.whenStable();
    fixture.detectChanges();
    return fixture;
  }

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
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
});
