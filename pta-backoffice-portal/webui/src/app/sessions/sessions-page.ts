import { Component, computed, inject, resource, signal } from '@angular/core';
import { Router, RouterLink } from '@angular/router';

import { day, mondayOf, plusDays, time, today } from '../api';
import { t } from '../i18n/i18n';
import { SortHeader, Sorting } from '../sort';
import { Session, SessionsService } from './sessions.service';

/** A week of sessions, Monday to Sunday, with their seats; the previous and next weeks. */
@Component({
  selector: 'pta-sessions-page',
  imports: [RouterLink, SortHeader],
  templateUrl: './sessions-page.html',
})
export class SessionsPage {
  private readonly service = inject(SessionsService);
  private readonly router = inject(Router);

  protected readonly monday = signal(mondayOf(today()));
  protected readonly sunday = computed(() => plusDays(this.monday(), 6));
  protected readonly sessions = resource({
    params: () => ({ from: this.monday(), to: this.sunday() }),
    loader: ({ params }) => this.service.list(params.from, params.to),
  });

  /** Day: the days one way or the other; any other column: the sessions of each day in its order. */
  protected readonly sorting = new Sorting<Session>('sessions', {
    day: (s) => s.day, time: (s) => s.start, session: (s) => s.title, instructor: (s) => s.instructor,
    location: (s) => s.location, seats: (s) => s.bookedSeats, status: (s) => !s.confirmed,
  }, { column: 'day' });
  /** The week's sessions grouped by day. */
  protected readonly days = computed(() => {
    const sessions = this.sessions.hasValue() ? this.sessions.value() : [];
    const byDay = new Map<string, Session[]>();
    for (const s of sessions) byDay.set(s.day, [...(byDay.get(s.day) ?? []), s]);
    const groups = [...byDay.entries()].map(([d, list]) => ({ day: d, sessions: list })).sort((a, b) => a.day.localeCompare(b.day));
    if (this.sorting.column() === 'day' || !this.sorting.column()) {
      return this.sorting.direction() === 'descending' ? groups.reverse() : groups;
    }
    return groups.map((g) => ({ ...g, sessions: this.sorting.sort(g.sessions) }));
  });

  protected day = day;
  protected readonly t = t;
  protected time = time;

  protected week(offset: number) {
    this.monday.set(offset === 0 ? mondayOf(today()) : plusDays(this.monday(), 7 * offset));
  }

  protected open(session: Session) {
    this.router.navigate(['/sessions', session.id]);
  }

  protected seats(s: Session): string {
    return s.maxSeats == null ? t('common.booked', { n: s.bookedSeats }) : `${s.bookedSeats} / ${s.maxSeats}`;
  }
}
