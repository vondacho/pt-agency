import { Component, computed, ElementRef, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';

import { t } from '../i18n/i18n';
import { titleOf } from '../i18n/translated';
import { mapLink } from '../map/map-link';
import { MapService } from '../map/map.service';
import { type Pin, VenueMap } from '../map/venue-map';
import { addDays, longDay, nowMinutes, today } from '../sessions/calendar';
import { hasStarted } from '../sessions/schedule';
import { type Session, shortTime } from '../sessions/session.model';
import { SessionService } from '../sessions/session.service';
import { type Venue, VenueService } from './venue.service';

const NEXT = 3;

/** Names the venue's place on the map; null when it has none. */
function placeOf({ position }: Venue): string | null {
  return position ? `${position.latitude},${position.longitude}` : null;
}

/**
 * Where the business's sessions take place, each venue with its next sessions; all of them on one map once the visitor
 * asks for it, a pin leading to its venue in the list. The list is complete without the map.
 */
@Component({
  selector: 'pta-venues-page',
  imports: [RouterLink, VenueMap],
  templateUrl: './venues-page.html',
  styleUrl: './venues-page.scss',
})
export class VenuesPage {
  private readonly host = inject<ElementRef<HTMLElement>>(ElementRef).nativeElement;
  private readonly map = inject(MapService).settings;
  protected readonly venues = inject(VenueService).venues;
  private readonly period = signal({ from: today(), to: addDays(today(), 27) });
  protected readonly sessions = inject(SessionService).sessionsIn(this.period);

  /** One pin per place: several rooms at the same address share it. */
  protected readonly pins = computed<Pin[]>(() => {
    const places = new Map<string, Pin>();
    for (const venue of this.venues.hasValue() ? this.venues.value() : []) {
      const id = placeOf(venue);
      if (!id || !venue.position) continue;
      const known = places.get(id);
      places.set(id, { id, name: known ? `${known.name}, ${venue.name}` : venue.name, latitude: venue.position.latitude, longitude: venue.position.longitude });
    }
    return [...places.values()];
  });
  protected readonly mappable = computed(() => this.map.hasValue() && !!this.map.value().tiles && this.pins().length > 0);
  protected readonly mapShown = signal(false);
  /** the place chosen on the map */
  protected readonly selected = signal<string | null>(null);

  /** The next sessions of each venue, by its id. */
  private readonly next = computed(() => {
    const byVenue = new Map<string, Session[]>();
    for (const session of this.sessions.hasValue() ? this.sessions.value() : []) {
      if (!session.venue || hasStarted(session, today(), nowMinutes())) continue;
      const known = byVenue.get(session.venue) ?? [];
      if (known.length < NEXT) byVenue.set(session.venue, [...known, session]);
    }
    return byVenue;
  });

  protected readonly t = t;
  protected readonly titleOf = titleOf;
  protected readonly mapLink = mapLink;
  protected readonly placeOf = placeOf;

  protected nextAt(venue: string): Session[] {
    return this.next().get(venue) ?? [];
  }

  protected when(session: Session): string {
    return `${longDay(session.day)}, ${shortTime(session.start)}–${shortTime(session.stop)}`;
  }

  protected link(session: Session) {
    return { view: 'day', date: session.day, focus: session.id, session: session.id };
  }

  /** A pin was chosen: its venue in the list, the first one there. */
  protected select(id: string) {
    this.selected.set(id);
    const venue = [...this.host.querySelectorAll<HTMLElement>('[data-place]')].find(e => e.dataset['place'] === id);
    venue?.focus({ preventScroll: true });
    venue?.scrollIntoView?.({ block: 'nearest' });
  }
}
