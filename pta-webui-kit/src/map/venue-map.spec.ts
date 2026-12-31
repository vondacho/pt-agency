import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import * as leaflet from 'leaflet';

import '../words.fixture';
import { LEAFLET, MapSettings } from './map.service';
import { Pin, Position, VenueMap } from './venue-map';

const settle = async () => { for (let i = 0; i < 5; i++) await new Promise(r => setTimeout(r)); };
const STUDIO: Pin = { id: 's', name: '<b>Studio</b>', latitude: 46.5172, longitude: 6.6291 };

describe('VenueMap', () => {
  let fixture: ComponentFixture<VenueMap>;
  let loads: number;

  /** With the real Leaflet; jsdom fetches no picture, so nothing is asked of a map server. */
  async function open(pins: Pin[], settings: MapSettings, editable = false, load: () => Promise<typeof leaflet> = async () => leaflet) {
    loads = 0;
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting(),
      { provide: LEAFLET, useValue: () => { loads++; return load(); } }] });
    fixture = TestBed.createComponent(VenueMap);
    fixture.componentRef.setInput('pins', pins);
    fixture.componentRef.setInput('editable', editable);
    const parent = TestBed.inject(HttpTestingController);
    TestBed.tick();
    parent.match('/api/map').forEach(r => r.flush(settings));
    await settle();
    fixture.detectChanges();
    await settle();
    fixture.detectChanges();
    return fixture.nativeElement as HTMLElement;
  }

  const TILES = { tiles: 'https://tiles.test/{z}/{x}/{y}.png', attribution: 'Made by <a href="https://maps.test">Maps</a>' };
  const pins = (page: HTMLElement) => [...page.querySelectorAll<HTMLElement>('.pta-map-pin')];

  it('shows the pins by name, and who made the map', async () => {
    const page = await open([STUDIO], TILES);
    expect(pins(page).map(p => p.title)).toEqual(['<b>Studio</b>']);
    expect(page.querySelector('.leaflet-control-attribution')?.textContent).toBe('Made by Maps');
    // a name is text, never HTML
    pins(page)[0].click();
    expect(page.querySelector('.leaflet-popup-content')?.textContent).toBe('<b>Studio</b>');
    expect(page.querySelector('.leaflet-popup-content b')).toBeNull();
    fixture.componentRef.setInput('pins', []);
    fixture.detectChanges();
    expect(pins(page)).toHaveLength(0);
  });

  it('gives the position clicked when it is edited, and only then', async () => {
    const moved: Position[] = [];
    const click = (page: HTMLElement) =>
      page.querySelector('.pta-map')!.dispatchEvent(new MouseEvent('click', { bubbles: true, clientX: 0, clientY: 0 }));
    let page = await open([STUDIO], TILES, true);
    fixture.componentInstance.moved.subscribe(p => moved.push(p));
    click(page);
    expect(moved).toHaveLength(1);
    expect(moved[0].latitude).toBeCloseTo(46.5172, 2);
    expect(String(moved[0].longitude)).toMatch(/^-?\d+(\.\d{1,6})?$/);

    TestBed.resetTestingModule();
    page = await open([STUDIO], TILES);
    fixture.componentInstance.moved.subscribe(p => moved.push(p));
    click(page);
    expect(moved).toHaveLength(1);
  });

  it('says so when it cannot be shown', async () => {
    const page = await open([STUDIO], TILES, false, () => Promise.reject(new Error('gone')));
    expect(page.querySelector('[role=status]')?.textContent).toContain('cannot be shown');
  });

  it('loads nothing without a map server', async () => {
    await open([STUDIO], {});
    expect(loads).toBe(0);
  });
});
