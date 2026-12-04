import { Component, computed, inject, resource, signal } from '@angular/core';
import { Router, RouterLink } from '@angular/router';

import { day, mondayOf, plusDays, time, today } from '../api';
import { t } from '../i18n/i18n';
import { Session, SessionsService } from './sessions.service';

/** A week of sessions, Monday to Sunday, with their seats; the previous and next weeks. */
@Component({
  selector: 'pta-sessions-page',
  imports: [RouterLink],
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

  /** The week's sessions grouped by day. */
  protected readonly days = computed(() => {
    const sessions = this.sessions.hasValue() ? this.sessions.value() : [];
    const byDay = new Map<string, Session[]>();
    for (const s of sessions) byDay.set(s.day, [...(byDay.get(s.day) ?? []), s]);
    return [...byDay.entries()].map(([d, list]) => ({ day: d, sessions: list }));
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
