import { Component, computed, inject, resource, signal } from '@angular/core';
import { RouterLink } from '@angular/router';

import { day, isoDate, mondayOf, plusDays, problemDetail, time, today } from '../api';
import { Key, locale, t, tp } from '../i18n/i18n';
import { AgendaService, AgendaSession, Attendance, CalendarSession, Participant } from './agenda.service';

/** The agenda's views: a day with who comes, a week, a month. */
export type View = 'day' | 'week' | 'month';
export const VIEWS: readonly View[] = ['day', 'week', 'month'];
/** the view the coach chose last, kept in the browser */
const VIEW_KEY = 'pta-agenda-view';

/** One day of the week or month views, with its sessions. */
interface CalendarDay {
  date: string;
  sessions: CalendarSession[];
  /** a day of the month grid outside the month */
  outside: boolean;
}

/** The first day of the month of {@code iso}, moved by {@code months}. */
function firstOfMonth(iso: string, months = 0): string {
  const [y, m] = iso.split('-').map(Number);
  return isoDate(new Date(y, m - 1 + months, 1));
}

function storedView(): View {
  try {
    const stored = localStorage.getItem(VIEW_KEY);
    return VIEWS.includes(stored as View) ? (stored as View) : 'day';
  } catch {
    return 'day';
  }
}

/**
 * The coach's agenda. A day: their sessions in order, each with who comes and how to reach them. A week or a month:
 * their sessions day by day, a day opening its own view.
 */
@Component({
  selector: 'pta-agenda-page',
  imports: [RouterLink],
  templateUrl: './agenda-page.html',
})
export class AgendaPage {
  private readonly service = inject(AgendaService);

  protected readonly views = VIEWS;
  protected readonly view = signal<View>(storedView());
  protected readonly date = signal(today());
  protected readonly isToday = computed(() => this.date() === today());
  protected readonly agenda = resource({
    params: () => (this.view() === 'day' ? { day: this.date() } : undefined),
    loader: ({ params }) => this.service.day(params.day),
  });

  /** the days the week or month view shows: a week from its Monday; a month's weeks, Monday to Sunday */
  protected readonly range = computed(() => {
    if (this.view() === 'week') {
      const from = mondayOf(this.date());
      return { from, to: plusDays(from, 6) };
    }
    const first = firstOfMonth(this.date());
    const from = mondayOf(first);
    const last = plusDays(firstOfMonth(this.date(), 1), -1);
    return { from, to: plusDays(mondayOf(last), 6) };
  });
  protected readonly calendar = resource({
    params: () => (this.view() === 'day' ? undefined : this.range()),
    loader: ({ params }) => this.service.calendar(params.from, params.to),
  });
  /** the week's or month's days, each with its sessions */
  protected readonly days = computed<CalendarDay[]>(() => {
    const { from, to } = this.range();
    const sessions = this.calendar.hasValue() ? this.calendar.value().sessions : [];
    const month = this.date().slice(0, 7);
    const days: CalendarDay[] = [];
    for (let d = from; d <= to; d = plusDays(d, 1)) {
      days.push({ date: d, sessions: sessions.filter(s => s.day === d), outside: this.view() === 'month' && !d.startsWith(month) });
    }
    return days;
  });
  protected readonly calendarEmpty = computed(() => this.days().every(d => d.outside || d.sessions.length === 0));
  /** the weekdays' short names, Monday first */
  protected readonly weekdays = computed(() => this.days().slice(0, 7).map(d => this.weekday(d.date)));
  /** the period shown includes today */
  protected readonly isCurrent = computed(() => {
    if (this.view() === 'day') return this.isToday();
    const { from, to } = this.range();
    return this.view() === 'week' ? from <= today() && today() <= to : this.date().slice(0, 7) === today().slice(0, 7);
  });
  protected readonly title = computed(() => {
    switch (this.view()) {
      case 'day':
        return this.isToday() ? t('agenda.today') : day(this.date(), true);
      case 'week': {
        const { from, to } = this.range();
        return new Intl.DateTimeFormat(locale(), { day: 'numeric', month: 'short', year: 'numeric', timeZone: 'UTC' })
          .formatRange(this.utc(from), this.utc(to));
      }
      case 'month':
        return this.utc(this.date()).toLocaleDateString(locale(), { month: 'long', year: 'numeric', timeZone: 'UTC' });
    }
  });
  protected readonly sessions = computed(() => (this.agenda.hasValue() ? this.agenda.value().sessions : []));
  /** the day spans several businesses: each session says whose it is */
  protected readonly several = computed(() => (this.agenda.hasValue() ? this.agenda.value().businesses?.length ?? 0 : 0) > 1);

  /** what the coach told since the day was loaded, by session and participant */
  private readonly told = signal<Record<string, Attendance | null>>({});
  protected readonly saving = signal<string | null>(null);
  protected readonly error = signal<string | null>(null);

  protected day = day;
  protected readonly t = t;
  protected time = time;

  protected readonly today = today;

  /** The previous (-1) or next (1) day, week or month; 0: the one of today. */
  protected move(offset: number) {
    if (offset === 0) this.date.set(today());
    else if (this.view() === 'month') this.date.set(firstOfMonth(this.date(), offset));
    else this.date.set(plusDays(this.date(), offset * (this.view() === 'week' ? 7 : 1)));
    this.told.set({});
    this.error.set(null);
  }

  protected show(view: View) {
    this.view.set(view);
    try {
      localStorage.setItem(VIEW_KEY, view);
    } catch {
      // not kept: the browser refuses storage
    }
    this.error.set(null);
  }

  /** A day of the week or month: its own view, with who comes. */
  protected open(date: string) {
    this.date.set(date);
    this.show('day');
    this.told.set({});
  }

  /** the label of the previous or next button, by view */
  protected step(direction: 'previous' | 'next'): string {
    const view = this.view();
    if (view === 'day') return t(direction === 'previous' ? 'agenda.previous' : 'agenda.next');
    const key = `agenda.${direction}${view === 'week' ? 'Week' : 'Month'}` as Key;
    return t(key);
  }

  protected current(): string {
    return t(this.view() === 'day' ? 'agenda.today' : this.view() === 'week' ? 'agenda.thisWeek' : 'agenda.thisMonth');
  }

  protected viewName(view: View): string {
    return t(view === 'day' ? 'agenda.viewDay' : view === 'week' ? 'agenda.viewWeek' : 'agenda.viewMonth');
  }

  /** Mon, Tue… in the page's language */
  protected weekday(date: string): string {
    return this.utc(date).toLocaleDateString(locale(), { weekday: 'short', timeZone: 'UTC' });
  }

  /** 7 Dec */
  protected dayMonth(date: string): string {
    return this.utc(date).toLocaleDateString(locale(), { day: 'numeric', month: 'short', timeZone: 'UTC' });
  }

  protected dayNumber(date: string): number {
    return Number(date.slice(8));
  }

  protected sessionCount(n: number): string {
    return tp('agenda.sessionCount', n);
  }

  /** the calendar spans several businesses: each session says whose it is */
  protected readonly severalInCalendar = computed(() => (this.calendar.hasValue() ? this.calendar.value().businesses?.length ?? 0 : 0) > 1);

  private utc(iso: string): Date {
    const [y, m, d] = iso.split('-').map(Number);
    return new Date(Date.UTC(y, m - 1, d));
  }

  /** Whether the participant came: what the coach just told, else what was recorded. */
  protected attendance(s: AgendaSession, p: Participant): Attendance | null {
    const key = `${s.id}:${p.id}`;
    const told = this.told();
    return key in told ? told[key] : p.attendance ?? null;
  }

  /** Can be told: a started session, a participant who had a seat. */
  protected tellable(s: AgendaSession, p: Participant): boolean {
    return s.started && p.status !== 'WAITING';
  }

  /** Tells whether the participant came; telling the same again clears it. */
  protected async tell(s: AgendaSession, p: Participant, attendance: Attendance) {
    const key = `${s.id}:${p.id}`;
    const value = this.attendance(s, p) === attendance ? null : attendance;
    this.saving.set(key);
    this.error.set(null);
    try {
      const recorded = await this.service.attendance(s.id, p.id, value, s.business?.id);
      this.told.update(told => ({ ...told, [key]: recorded }));
    } catch (e) {
      this.error.set(problemDetail(e));
    } finally {
      this.saving.set(null);
    }
  }

  /** e.g. "2 came · 1 no-show · 1 to tell" for a started session */
  protected summary(s: AgendaSession): string {
    const seated = s.participants.filter(p => p.status !== 'WAITING');
    const came = seated.filter(p => this.attendance(s, p) === 'ATTENDED').length;
    const missed = seated.filter(p => this.attendance(s, p) === 'NO_SHOW').length;
    const open = seated.length - came - missed;
    return [t('agenda.summaryCame', { n: came }), t('agenda.summaryNoShow', { n: missed }),
      ...(open > 0 ? [t('agenda.summaryOpen', { n: open })] : [])].join(' · ');
  }

  protected seats(s: AgendaSession | CalendarSession): string {
    if (s.format) return s.people && s.people > 1 ? tp('agenda.people', s.people) : t('agenda.oneToOne');
    return s.maxSeats == null ? t('agenda.booked', { n: s.bookedSeats }) : `${s.bookedSeats} / ${s.maxSeats}`;
  }

  protected where(s: AgendaSession | CalendarSession): string {
    const known = ['HOME', 'GYM', 'OUTDOOR', 'REMOTE'];
    const format = s.format && known.includes(s.format) ? t(`formats.${s.format}` as Key) : s.format;
    return s.format ? `${format} · ${s.location}` : s.location;
  }

  protected status(p: Participant): string {
    return t(p.status === 'WAITING' ? 'agenda.statusWaiting' : p.status === 'PREBOOKED' ? 'agenda.statusPrebooked' : 'agenda.statusBooked');
  }
}
