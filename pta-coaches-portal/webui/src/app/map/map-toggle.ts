import { NgComponentOutlet } from '@angular/common';
import { Component, computed, inject, input, signal, type Type } from '@angular/core';

import { t } from '../i18n/i18n';
import { MapService } from './map.service';
import type { Pin } from './venue-map';

/**
 * "Show the map", then the map: nothing is asked of the map server before, and the map's code is not in the portal's
 * first load. Absent when the map does not cover the venue's country. (As in pta-customers-portal.)
 */
@Component({
  selector: 'pta-map-toggle',
  imports: [NgComponentOutlet],
  template: `
    @if (available()) {
      <button type="button" class="show-map" [attr.aria-expanded]="shown()" (click)="toggle()">{{ t(shown() ? 'map.hide' : 'map.show') }}</button>
      @if (shown()) {
        @if (map(); as component) {
          <div class="map"><ng-container *ngComponentOutlet="component; inputs: { pins: pins() }" /></div>
        } @else if (failed()) {
          <p role="status">{{ t('map.failed') }}</p>
        }
      }
    }
  `,
  styles: `
    /* beside the venue's address, the map across below it all */
    :host { display: contents; }
    :is(.map, p) { flex-basis: 100%; order: 1; }
    .show-map {
      padding: 0.3rem 0.9rem; border: 1px solid var(--border); border-radius: 999px;
      background: var(--surface); color: var(--text); font: inherit; cursor: pointer;
    }
    .show-map:focus-visible { outline: 2px solid var(--accent); outline-offset: 2px; }
    p { margin: 0; color: var(--caution); }
  `,
})
export class MapToggle {
  readonly pins = input.required<readonly Pin[]>();
  readonly country = input<string | null>();
  protected readonly t = t;
  protected readonly shown = signal(false);
  protected readonly failed = signal(false);
  protected readonly map = signal<Type<unknown> | null>(null);
  private readonly service = inject(MapService);
  protected readonly available = computed(() => this.service.covers(this.country()));

  protected toggle() {
    this.shown.set(!this.shown());
    if (!this.shown() || this.map()) return;
    this.failed.set(false);
    import('./venue-map').then(m => this.map.set(m.VenueMap), () => this.failed.set(true));
  }
}
