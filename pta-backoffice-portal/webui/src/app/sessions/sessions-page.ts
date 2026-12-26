import { Component, computed, inject, resource, signal } from '@angular/core';
import { Router, RouterLink } from '@angular/router';

import { day, mondayOf, plusDays, problemDetail, time, today } from '../api';
import { t, tp } from '../i18n/i18n';
import { SortHeader, Sorting } from '../sort';
import { Candidate, Instructor, Session, SessionsService } from './sessions.service';

/** A week of sessions, Monday to Sunday, with their seats; the previous and next weeks. Those
 * without an instructor are marked, can be shown alone, and are given one here. */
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
  /** only the sessions without an instructor; kept from week to week */
  protected readonly onlyToAssign = signal(false);
  protected readonly toAssign = computed(() => this.sessions.hasValue() ? this.sessions.value().filter(s => !s.instructor).length : 0);
  protected readonly instructors = this.service.instructors;
  /** Those free for each session without an instructor, best first; read again with the week, as each assignment counts. */
  private readonly proposals = resource({
    params: () => this.toAssign() ? { from: this.monday(), to: this.sunday(), week: this.sessions.value() } : undefined,
    loader: ({ params }) => this.service.proposals(params.from, params.to),
  });
  private readonly candidates = computed(() =>
    new Map((this.proposals.hasValue() ? this.proposals.value() : []).map(p => [p.session, p.candidates])));
  /** the instructor chosen for a session, before it is confirmed */
  protected readonly choice = signal<{ session: string; instructor: string } | null>(null);
  protected readonly busy = signal(false);
  protected readonly error = signal('');
  protected readonly done = signal('');

  /** The week's sessions grouped by day. */
  protected readonly days = computed(() => {
    const sessions = this.sessions.hasValue() ? this.sessions.value().filter(s => !this.onlyToAssign() || !s.instructor) : [];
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

  /** Undefined while unknown: every instructor is then offered alike. */
  protected free(session: Session): Candidate[] | undefined {
    return this.candidates().get(session.id);
  }

  protected notFree(session: Session): Instructor[] {
    const free = new Set(this.free(session)?.map(c => c.id));
    return this.instructors.value().filter(i => !free.has(i.id));
  }

  /** What the order comes from, in words. */
  protected why(c: Candidate): string {
    return `${c.rating == null ? t('proposal.unrated') : `${c.rating}/5`}, ${tp('proposal.sessions', c.sessions)}`;
  }

  protected chosen(session: Session, instructor: string): boolean {
    const choice = this.choice();
    return choice?.session === session.id && choice.instructor === instructor;
  }

  protected choose(session: Session, instructor: string) {
    this.choice.set(instructor ? { session: session.id, instructor } : null);
  }

  protected async assign(session: Session, following: boolean) {
    const choice = this.choice();
    if (choice?.session !== session.id) return;
    this.busy.set(true);
    this.error.set('');
    this.done.set('');
    try {
      const changed = await this.service.assign(session.id, choice.instructor, following);
      if (!changed) return;
      const name = this.instructors.value().find(i => i.id === choice.instructor)?.name ?? '';
      this.done.set(tp('assign.done', changed.length, { name, title: session.title, day: day(session.day) }));
      this.choice.set(null);
      this.sessions.reload();
    } catch (e) {
      this.error.set(problemDetail(e));
    } finally {
      this.busy.set(false);
    }
  }

  protected open(session: Session) {
    this.router.navigate(['/sessions', session.id]);
  }

  protected seats(s: Session): string {
    return s.maxSeats == null ? t('common.booked', { n: s.bookedSeats }) : `${s.bookedSeats} / ${s.maxSeats}`;
  }
}
