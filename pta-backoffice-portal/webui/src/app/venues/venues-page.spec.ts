import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import * as leaflet from 'leaflet';

import { configure } from '../i18n/i18n';
import { LEAFLET, type MapSettings } from '@pta/webui-kit/map/map.service';
import { VenuesPage } from './venues-page';

const settle = async () => { for (let i = 0; i < 5; i++) await new Promise(r => setTimeout(r)); };
const STUDIO = { id: 'v1', name: 'Studio', address: 'Rue du Lac 12, Lausanne', position: { latitude: 46.5172, longitude: 6.6291 }, country: 'CH' };
const PARK = { id: 'v2', name: 'Park', address: 'Parc de Milan', country: 'CH' };
const HALL = { id: 'v3', name: 'Hall', address: 'Rua Augusta' };
const COVERED = { tiles: 'https://tiles.test/{z}/{x}/{y}.png', countries: ['CH', 'LI'], searched: ['CH', 'LI'] };

describe('VenuesPage', () => {
  // no tiles: the page works without a map
  async function open(settings: MapSettings = { ...COVERED, tiles: undefined }, currency = 'CHF') {
    configure(null, 'en');
    TestBed.configureTestingModule({ providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting(),
      { provide: LEAFLET, useValue: async () => leaflet }] });
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(VenuesPage);
    const page = fixture.nativeElement as HTMLElement;
    const show = async () => { await settle(); fixture.detectChanges(); await settle(); };
    const venues = async () => {
      await show();
      http.match('/api/venues').filter(r => !r.cancelled).forEach(r => r.flush([STUDIO, PARK, HALL]));
      await show();
    };
    fixture.detectChanges();
    await show();
    http.expectOne('/api/map').flush(settings);
    http.expectOne('/api/me').flush({ name: 'Dana', staff: true, business: { id: 'b', name: 'B', currency } });
    await venues();
    const button = (label: string) => [...page.querySelectorAll('button')].find(b => (b.getAttribute('aria-label') ?? b.textContent)!.trim() === label)!;
    const click = async (label: string) => { button(label).click(); await show(); };
    const input = (name: string) => page.querySelector<HTMLInputElement>(`[formcontrolname=${name}]`)!;
    const type = async (name: string, value: string) => {
      input(name).value = value;
      input(name).dispatchEvent(new Event('input'));
      await show();
    };
    const at = () => [input('latitude').value, input('longitude').value];
    return { http, page, show, venues, button, click, type, at };
  }

  it('tells which venues are not on the map, or in no country yet', async () => {
    const { page } = await open(COVERED);
    expect([...page.querySelectorAll('tbody tr')].map(r => r.querySelector('.badge')?.textContent)).toEqual([undefined, 'Not on the map', 'Country missing']);
  });

  it('places the address found, and saves it there', async () => {
    const { http, page, show, venues, click, at } = await open();
    await click('Change Park');
    expect(at()).toEqual(['', '']);
    await click('Find on the map');
    const asked = http.expectOne(r => r.url === '/api/geocode');
    expect(asked.request.params.toString()).toBe('q=Parc%20de%20Milan&lang=en');
    asked.flush([{ label: 'Parc de Milan, Lausanne', latitude: 46.5147, longitude: 6.6219 }]);
    await show();
    expect(at()).toEqual(['46.5147', '6.6219']);
    page.querySelector('form')!.dispatchEvent(new Event('submit'));
    const put = http.expectOne('/api/venues/v2');
    expect(put.request.body).toEqual({ name: 'Park', address: 'Parc de Milan', accessNotes: '', mapUrl: '', country: 'CH', position: { latitude: 46.5147, longitude: 6.6219 } });
    put.flush(PARK);
    await venues();
    expect(page.querySelector('[role=status]')?.textContent).toContain('Park');
  });

  it('lets staff choose among several places, and says when there is none', async () => {
    const { http, page, show, click, at } = await open();
    await click('Change Park');
    await click('Find on the map');
    http.expectOne(r => r.url === '/api/geocode').flush([
      { label: 'Milan, Lausanne', latitude: 46.5, longitude: 6.6 }, { label: 'Milano', latitude: 45.46, longitude: 9.19 }]);
    await show();
    expect(at()).toEqual(['', '']);
    await click('Milano');
    expect(at()).toEqual(['45.46', '9.19']);
    await click('Find on the map');
    http.expectOne(r => r.url === '/api/geocode').flush([]);
    await show();
    expect(page.textContent).toContain('place the pin by hand');
  });

  it('has a map and a search in the countries covered only', async () => {
    const { http, page, show, click } = await open(COVERED);
    const country = () => page.querySelector<HTMLSelectElement>('select')!;
    const choose = async (code: string) => { country().value = code; country().dispatchEvent(new Event('change')); await show(); };
    // the currency tells the country of one without
    await click('Change Hall');
    expect(country().value).toBe('CH');
    const shown = () => [!!page.querySelector('pta-venue-map'), page.textContent!.includes('Find on the map')];
    expect(shown()).toEqual([true, true]);
    await choose('PT');
    expect(shown()).toEqual([false, false]);
    expect(page.querySelector('[formcontrolname=latitude]')).not.toBeNull();
    await choose('LI');
    expect(shown()).toEqual([true, true]);
    await choose('');
    page.querySelector('form')!.dispatchEvent(new Event('submit'));
    await show();
    expect(page.querySelector('[role=alert]')?.textContent).toContain('country');
    http.expectNone('/api/venues/v3');
  });

  it('supposes no country for a business with another currency', async () => {
    const { page, click } = await open(COVERED, 'EUR');
    await click('New venue');
    expect(page.querySelector<HTMLSelectElement>('select')!.value).toBe('');
  });

  it('takes a venue off the map', async () => {
    const { http, page, click } = await open();
    await click('Change Studio');
    await click('Remove the pin');
    page.querySelector('form')!.dispatchEvent(new Event('submit'));
    expect(http.expectOne('/api/venues/v1').request.body.position).toBeNull();
  });

  it('refuses half a position, or one off the map', async () => {
    const { http, page, show, click, type } = await open({});
    expect(page.textContent).not.toContain('Find on the map');
    await click('Change Park');
    for (const [latitude, longitude] of [['46.5', ''], ['91', '6']]) {
      await type('latitude', latitude);
      await type('longitude', longitude);
      page.querySelector('form')!.dispatchEvent(new Event('submit'));
      await show();
      expect(page.querySelector('[role=alert]')?.textContent).toContain('latitude');
    }
    http.expectNone('/api/venues/v2');
  });
});
