import { NgComponentOutlet } from '@angular/common';
import { Component, computed, inject, input, signal, type Type } from '@angular/core';

import { say } from '../i18n';
import { MapService } from './map.service';
import type { Pin } from './venue-map';

/**
 * "Show the map", then the map: nothing is asked of the map server before, and the map's code is not in the portal's
 * first load. Absent when the map does not cover the venue's country. Says the portal's `map.show`, `map.hide` and
 * `map.failed`.
 */
@Component({
  selector: 'pta-map-toggle',
  imports: [NgComponentOutlet],
  template: `
    @if (available()) {
      <button type="button" class="toggle" [attr.aria-expanded]="shown()" [attr.aria-label]="venue() ? word() + ' · ' + venue() : null" (click)="toggle()">{{ word() }}</button>
      @if (shown()) {
        @if (map(); as component) {
          <div class="map"><ng-container *ngComponentOutlet="component; inputs: { pins: pins() }" /></div>
        } @else if (failed()) {
          <p role="status">{{ say('map.failed') }}</p>
        }
      }
    }
  `,
  styles: `
    :host { display: grid; gap: 0.5rem; }
    /* in a grid of two columns: the button in its top right corner, the map across below */
    :host(.corner) { display: contents; }
    :host(.corner) .toggle { grid-area: 1 / 2; align-self: start; }
    :host(.corner) :is(.map, p) { grid-column: 1 / -1; }
    /* in a line that wraps, beside the venue's address: the map across below it all */
    :host(.beside) { display: contents; }
    :host(.beside) :is(.map, p) { flex-basis: 100%; order: 1; }
    .toggle {
      display: inline-block; justify-self: start; padding: 0.4rem 0.9rem; border: 1px solid var(--border); border-radius: 999px;
      background: var(--surface); color: var(--text); font: inherit; cursor: pointer;
    }
    :host(.beside) .toggle { padding-block: 0.3rem; }
    .toggle:focus-visible { outline: 2px solid var(--accent); outline-offset: 2px; }
    p { margin: 0; color: var(--caution); }
  `,
})
export class MapToggle {
  readonly pins = input.required<readonly Pin[]>();
  readonly country = input<string | null>();
  /** the venue's name, read out with the button where there are several */
  readonly venue = input<string>();
  protected readonly say = say;
  protected readonly shown = signal(false);
  protected readonly failed = signal(false);
  protected readonly map = signal<Type<unknown> | null>(null);
  private readonly service = inject(MapService);
  protected readonly available = computed(() => this.service.covers(this.country()));

  protected readonly word = computed(() => say(this.shown() ? 'map.hide' : 'map.show'));

  protected toggle() {
    this.shown.set(!this.shown());
    if (!this.shown() || this.map()) return;
    this.failed.set(false);
    import('./venue-map').then(m => this.map.set(m.VenueMap), () => this.failed.set(true));
  }
}
