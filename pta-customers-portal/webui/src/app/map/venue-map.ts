import {
  afterRenderEffect, Component, DestroyRef, effect, ElementRef, inject, input, output, signal, viewChild, ViewEncapsulation,
} from '@angular/core';
import type * as Leaflet from 'leaflet';

import { t } from '../i18n/i18n';
import { LEAFLET, MapService } from './map.service';

export interface Position {
  latitude: number;
  longitude: number;
}

/** A place on the map, by its name. */
export interface Pin extends Position {
  id: string;
  name: string;
}

/** Shown when there is no pin, nor anything near: Switzerland. */
const NOWHERE: Position = { latitude: 46.8, longitude: 8.2 };
const STREET = 16;

/**
 * A map with pins, from the business's map server. It contacts that server as soon as it is shown: on the customer site,
 * only once the visitor asks for it. Editable, a click or a dragged pin gives a new position. (The same in
 * pta-backoffice-portal, without `selected`, and pta-customers-portal: no shared library yet.)
 */
@Component({
  selector: 'pta-venue-map',
  template: `
    <div #map class="pta-map" role="region" [attr.aria-label]="t('map.label')"></div>
    @if (failed()) { <p class="pta-map-failed" role="status">{{ t('map.failed') }}</p> }
  `,
  styleUrl: './venue-map.scss',
  encapsulation: ViewEncapsulation.None,
})
export class VenueMap {
  readonly pins = input.required<readonly Pin[]>();
  readonly editable = input(false);
  /** where to look when there is no pin yet */
  readonly near = input<Position | null>(null);
  readonly moved = output<Position>();
  /** the pin chosen, by its id */
  readonly selected = output<string>();

  protected readonly t = t;
  protected readonly failed = signal(false);
  private readonly settings = inject(MapService).settings;
  private readonly load = inject(LEAFLET);
  private readonly host = viewChild.required<ElementRef<HTMLElement>>('map');
  private readonly drawn = signal<{ L: typeof Leaflet; map: Leaflet.Map; markers: Leaflet.LayerGroup } | null>(null);
  private started = false;
  private destroyed = false;

  constructor() {
    // once the settings are known, and its place on the page is there
    afterRenderEffect(() => {
      const { tiles, attribution } = this.settings.value();
      if (!tiles || this.started) return;
      this.started = true;
      void this.draw(this.host().nativeElement, tiles, attribution);
    });
    effect(() => this.place(this.pins()));
    inject(DestroyRef).onDestroy(() => {
      this.destroyed = true;
      this.drawn()?.map.remove();
    });
  }

  private async draw(host: HTMLElement, tiles: string, attribution?: string) {
    let L: typeof Leaflet;
    try {
      L = await this.load();
    } catch {
      this.failed.set(true);
      return;
    }
    if (this.destroyed) return;
    // on a page that scrolls, the wheel scrolls the page; the map has its buttons
    const map = L.map(host, { scrollWheelZoom: this.editable() });
    map.attributionControl.setPrefix(false);
    const near = this.near();
    map.setView(near ? [near.latitude, near.longitude] : [NOWHERE.latitude, NOWHERE.longitude], near ? 12 : 7);
    let shown = false;
    // the server is told which site shows its maps (OpenStreetMap's asks for it), not which page
    L.tileLayer(tiles, { attribution, maxZoom: 19, referrerPolicy: 'strict-origin-when-cross-origin' })
      .on('tileload', () => { shown = true; this.failed.set(false); })
      .on('tileerror', () => { if (!shown) this.failed.set(true); })
      .addTo(map);
    if (this.editable()) map.on('click', e => this.give(e.latlng));
    this.drawn.set({ L, map, markers: L.layerGroup().addTo(map) });
  }

  private place(pins: readonly Pin[]) {
    const drawn = this.drawn();
    if (!drawn) return;
    const { L, map, markers } = drawn;
    markers.clearLayers();
    for (const pin of pins) {
      const marker = L.marker([pin.latitude, pin.longitude], {
        draggable: this.editable(), title: pin.name, alt: pin.name,
        icon: L.divIcon({ className: 'pta-map-pin', html: PIN, iconSize: [30, 40], iconAnchor: [15, 39], popupAnchor: [0, -36] }),
      });
      marker.on('dragend', () => this.give(marker.getLatLng()));
      // as text: a venue's name is no HTML
      if (!this.editable()) marker.bindPopup(() => Object.assign(document.createElement('strong'), { textContent: pin.name }));
      marker.on('click', () => this.selected.emit(pin.id));
      markers.addLayer(marker);
    }
    if (pins.length === 1) {
      const at: Leaflet.LatLngTuple = [pins[0].latitude, pins[0].longitude];
      // a pin moved within the view leaves it as it is
      if (map.getZoom() < 13 || !map.getBounds().contains(at)) map.setView(at, STREET);
    } else if (pins.length) {
      map.fitBounds(L.latLngBounds(pins.map((p): Leaflet.LatLngTuple => [p.latitude, p.longitude])), { padding: [36, 36], maxZoom: STREET });
    }
  }

  private give(at: Leaflet.LatLng) {
    const { lat, lng } = at.wrap();
    // a tenth of a metre
    this.moved.emit({ latitude: Number(lat.toFixed(6)), longitude: Number(lng.toFixed(6)) });
  }
}

const PIN = '<svg viewBox="0 0 30 40" aria-hidden="true"><path d="M15 1C7.3 1 1 7.2 1 14.9 1 25.3 15 39 15 39s14-13.7 14-24.1C29 7.2 22.7 1 15 1Z"/><circle cx="15" cy="15" r="5"/></svg>';
