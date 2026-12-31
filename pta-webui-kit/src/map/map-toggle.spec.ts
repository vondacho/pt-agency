import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import * as leaflet from 'leaflet';

import '../words.fixture';
import { LEAFLET } from './map.service';
import { MapToggle } from './map-toggle';

describe('MapToggle', () => {
  let loads: number;

  async function open(country: string | null, venue?: string) {
    loads = 0;
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting(),
      { provide: LEAFLET, useValue: async () => { loads++; return leaflet; } }] });
    const fixture = TestBed.createComponent(MapToggle);
    fixture.componentRef.setInput('pins', [{ id: 's', name: 'Studio', latitude: 46.5, longitude: 6.6 }]);
    fixture.componentRef.setInput('country', country);
    fixture.componentRef.setInput('venue', venue);
    fixture.detectChanges();
    TestBed.inject(HttpTestingController).expectOne('/api/map').flush({ tiles: 'https://tiles.test/{z}/{x}/{y}.png', countries: ['CH'] });
    await fixture.whenStable();
    fixture.detectChanges();
    return { fixture, page: fixture.nativeElement as HTMLElement };
  }

  it('fetches the map only once asked, and hides it again', async () => {
    const { fixture, page } = await open('CH');
    const button = page.querySelector('button')!;
    expect([button.textContent, button.getAttribute('aria-expanded'), button.getAttribute('aria-label')]).toEqual(['Show the map', 'false', null]);
    expect(loads).toBe(0);
    button.click();
    await vi.waitFor(async () => {
      fixture.detectChanges();
      await fixture.whenStable();
      expect(page.querySelector('.pta-map-pin')).not.toBeNull();
    }, 4000);
    expect([button.textContent, button.getAttribute('aria-expanded')]).toEqual(['Hide the map', 'true']);
    button.click();
    fixture.detectChanges();
    expect(page.querySelector('.pta-map')).toBeNull();
  });

  it('reads the venue\'s name out where there are several', async () => {
    const { page } = await open('CH', 'Studio');
    expect(page.querySelector('button')!.getAttribute('aria-label')).toBe('Show the map · Studio');
  });

  it('is absent where the map does not reach', async () => {
    expect((await open('PT')).page.querySelector('button')).toBeNull();
    TestBed.resetTestingModule();
    expect((await open(null)).page.querySelector('button')).toBeNull();
  });
});
