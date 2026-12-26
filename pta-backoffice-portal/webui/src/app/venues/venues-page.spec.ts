import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';

import { configure } from '../i18n/i18n';
import type { MapSettings } from '../map/map.service';
import { VenuesPage } from './venues-page';

const settle = async () => { for (let i = 0; i < 5; i++) await new Promise(r => setTimeout(r)); };
const STUDIO = { id: 'v1', name: 'Studio', address: 'Rue du Lac 12, Lausanne', position: { latitude: 46.5172, longitude: 6.6291 } };
const PARK = { id: 'v2', name: 'Park', address: 'Parc de Milan' };

describe('VenuesPage', () => {
  // no tiles: the page works without a map
  async function open(settings: MapSettings = { search: true }) {
    configure(null, 'en');
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(VenuesPage);
    const page = fixture.nativeElement as HTMLElement;
    const show = async () => { await settle(); fixture.detectChanges(); await settle(); };
    const venues = async () => {
      await show();
      http.match('/api/venues').filter(r => !r.cancelled).forEach(r => r.flush([STUDIO, PARK]));
      await show();
    };
    fixture.detectChanges();
    await show();
    http.expectOne('/api/map').flush(settings);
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

  it('tells which venues are not on the map', async () => {
    const { page } = await open();
    expect([...page.querySelectorAll('tbody tr')].map(r => !!r.querySelector('.badge'))).toEqual([false, true]);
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
    expect(put.request.body).toEqual({ name: 'Park', address: 'Parc de Milan', accessNotes: '', mapUrl: '', position: { latitude: 46.5147, longitude: 6.6219 } });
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
