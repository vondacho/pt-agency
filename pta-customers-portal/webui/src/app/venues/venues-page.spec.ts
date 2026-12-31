import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import * as leaflet from 'leaflet';

import { LEAFLET } from '@pta/webui-kit/map/map.service';
import { addDays, today } from '@pta/webui-kit/dates';
import type { Venue } from './venue.service';
import { VenuesPage } from './venues-page';

const settle = async () => { for (let i = 0; i < 5; i++) await new Promise(r => setTimeout(r)); };
const STUDIO: Venue = { id: 'v1', name: 'Studio', address: 'Rue du Lac 12', accessNotes: 'Ring twice', position: { latitude: 46.5172, longitude: 6.6291 }, country: 'CH' };
const PARK: Venue = { id: 'v2', name: 'Park', address: 'Avenue de Milan', position: { latitude: 46.5147, longitude: 6.6219 }, country: 'CH' };
const HALL: Venue = { id: 'v3', name: 'Hall' };
const LISBON: Venue = { id: 'v5', name: 'Lisboa', position: { latitude: 38.72, longitude: -9.14 }, country: 'PT' };

describe('VenuesPage', () => {
  let http: HttpTestingController;
  let fixture: ComponentFixture<VenuesPage>;
  let loads: number;
  const session = (id: string, venue: string | null, days: number) =>
    ({ id, title: id, day: addDays(today(), days), start: '10:00:00', stop: '11:00:00', location: 'x', bookedSeats: 0, waitlisted: 0, confirmed: true, venue });

  async function show() {
    await settle();
    fixture.detectChanges();
    await settle();
    fixture.detectChanges();
  }

  async function open(venues: Venue[], sessions: unknown[] | null, tiles?: string) {
    loads = 0;
    TestBed.configureTestingModule({ providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting(),
      { provide: LEAFLET, useValue: async () => { loads++; return leaflet; } }] });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(VenuesPage);
    fixture.detectChanges();
    http.expectOne('/api/venues').flush(venues);
    http.expectOne('/api/map').flush({ tiles, countries: ['CH', 'LI'] });
    const asked = http.expectOne(r => r.url === '/api/sessions');
    expect(asked.request.params.get('from')).toBe(today());
    if (sessions) asked.flush(sessions); else asked.flush(null, { status: 503, statusText: 'Unavailable' });
    await show();
    return fixture.nativeElement as HTMLElement;
  }

  it('lists the venues with their next three sessions, and leads to them', async () => {
    const page = await open([STUDIO, HALL], [session('a', 'v1', 1), session('elsewhere', null, 1), session('b', 'v1', 2), session('c', 'v1', 3), session('d', 'v1', 4)]);
    const [studio, hall] = [...page.querySelectorAll('.venue')];
    expect(studio.textContent).toContain('Ring twice');
    expect(studio.querySelector('a[target=_blank]')).toBeNull();
    const next = [...studio.querySelectorAll('.next a')];
    expect(next.map(a => a.textContent)).toEqual(['a', 'b', 'c']);
    expect(next[0].getAttribute('href')).toBe(`/sessions?view=day&date=${addDays(today(), 1)}&focus=a&session=a`);
    expect(hall.querySelector('a')).toBeNull();
    expect(hall.textContent).toContain('No session in the next four weeks.');
    // no map server: no map
    expect(page.querySelector('.toggle')).toBeNull();
  });

  it('shows every placed venue on one map when asked, a pin leading to its venue', async () => {
    const page = await open([STUDIO, PARK, HALL, { ...PARK, id: 'v4', name: 'Pavilion' }, LISBON], [], 'https://tiles.test/{z}/{x}/{y}.png');
    expect(loads).toBe(0);
    page.querySelector<HTMLButtonElement>('.toggle')!.click();
    await show();
    expect(loads).toBe(1);
    const pins = [...page.querySelectorAll<HTMLElement>('.pta-map-pin')];
    expect(pins.map(p => p.title)).toEqual(['Studio', 'Park, Pavilion']);
    pins[1].click();
    fixture.detectChanges();
    expect([...page.querySelectorAll('.venue.is-selected h2')].map(h => h.textContent)).toEqual(['Park', 'Pavilion']);
  });

  it('shows a venue on its own map when asked', async () => {
    const page = await open([STUDIO, HALL], [], 'https://tiles.test/{z}/{x}/{y}.png');
    // a single place: no map of all
    expect(page.querySelector('.map')).toBeNull();
    const buttons = [...page.querySelectorAll<HTMLButtonElement>('.venue .toggle')];
    expect(buttons.map(b => [b.textContent, b.getAttribute('aria-label')])).toEqual([['Show the map', 'Show the map · Studio']]);
    expect(loads).toBe(0);
    buttons[0].click();
    await vi.waitFor(async () => { await show(); expect(page.querySelector('.venue .pta-map-pin')).not.toBeNull(); }, 4000);
    expect([...page.querySelectorAll<HTMLElement>('.pta-map-pin')].map(p => p.title)).toEqual(['Studio']);
    buttons[0].click();
    fixture.detectChanges();
    expect(page.querySelector('.pta-map-pin')).toBeNull();
  });

  it('has no map for venues it does not cover, only the link their staff gave', async () => {
    const page = await open([{ ...LISBON, mapUrl: 'https://map.example/lisboa' }, { ...PARK, country: null }], [], 'https://tiles.test/{z}/{x}/{y}.png');
    expect(page.querySelector('.toggle')).toBeNull();
    expect([...page.querySelectorAll('.venue a')].map(a => a.getAttribute('href'))).toEqual(['https://map.example/lisboa']);
  });

  it('keeps the venues when the sessions cannot be read', async () => {
    const page = await open([STUDIO], null);
    expect(page.querySelector('[role=alert]')?.textContent).toContain('next sessions could not be loaded');
    expect(page.querySelector('.venue')?.textContent).toContain('Rue du Lac 12');
    expect(page.textContent).not.toContain('No session in the next');
  });
});
