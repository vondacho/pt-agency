import { Component, computed, inject, resource, signal } from '@angular/core';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';

import { day, isoDate, mondayOf, plusDays, time, today } from '../api';
import { Key, locale, t, tp } from '../i18n/i18n';
import { seats, where } from './agenda-format';
import { SortHeader, Sorting } from '@pta/webui-kit/sort';
import { AgendaService, CalendarSession } from './agenda.service';

/** The agenda's views: a day, a week (both a table of their sessions), a month. */
export type View = 'day' | 'week' | 'month';
export const VIEWS: readonly View[] = ['day', 'week', 'month'];
/** the view the coach chose last, kept in the browser */
const VIEW_KEY = 'pta-agenda-view';

/** One day of the views, with its sessions. */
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

/** A date as the URL gives it (?date=2026-12-09), else none. */
function dateParam(value: string | null): string | null {
  return value && /^\d{4}-\d{2}-\d{2}$/.test(value) ? value : null;
}

/**
 * The coach's agenda, as the back office's sessions: a day or a week is a table of their sessions grouped by day, a
 * session opening its own page (who comes, who came); a month is a calendar, a day opening the day's view.
 */
@Component({
  selector: 'pta-agenda-page',
  imports: [RouterLink, SortHeader],
  templateUrl: './agenda-page.html',
})
export class AgendaPage {
  private readonly service = inject(AgendaService);
  private readonly router = inject(Router);

  protected readonly views = VIEWS;
  protected readonly view = signal<View>(storedView());
  /** the day shown, or one of the week or month shown; back from a session, its day */
  protected readonly date = signal(dateParam(inject(ActivatedRoute).snapshot.queryParamMap.get('date')) ?? today());
  protected readonly isToday = computed(() => this.date() === today());

  /** the days the view shows: the day; a week from its Monday; a month's weeks, Monday to Sunday */
  protected readonly range = computed(() => {
    if (this.view() === 'day') return { from: this.date(), to: this.date() };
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
    params: () => this.range(),
    loader: ({ params }) => this.service.calendar(params.from, params.to),
  });
  /** the view's days, each with its sessions */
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
  /** the day's or week's days that have sessions, for the table */
  /** The list's order. Day: the days one way or the other; any other column: the sessions of each day in its order. */
  protected readonly sorting = new Sorting<CalendarSession>('agenda', {
    day: (s) => s.day, time: (s) => s.start, session: (s) => s.title, business: (s) => s.business?.name,
    location: (s) => where(s), seats: (s) => s.bookedSeats, status: (s) => (s.format ? null : !s.confirmed),
  }, { column: 'day' });
  protected readonly groups = computed(() => {
    const groups = this.days().filter(d => d.sessions.length > 0);
    const column = this.sorting.column();
    if (column === 'day' || !column) return this.sorting.direction() === 'descending' ? [...groups].reverse() : groups;
    return groups.map(g => ({ ...g, sessions: this.sorting.sort(g.sessions) }));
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
  /** the sessions span several businesses: each says whose it is */
  protected readonly several = computed(() => (this.calendar.hasValue() ? this.calendar.value().businesses?.length ?? 0 : 0) > 1);

  protected day = day;
  protected readonly t = t;
  protected time = time;
  protected readonly today = today;
  protected readonly seats = seats;
  protected readonly where = where;

  /** The previous (-1) or next (1) day, week or month; 0: the one of today. */
  protected move(offset: number) {
    if (offset === 0) this.date.set(today());
    else if (this.view() === 'month') this.date.set(firstOfMonth(this.date(), offset));
    else this.date.set(plusDays(this.date(), offset * (this.view() === 'week' ? 7 : 1)));
  }

  protected show(view: View) {
    this.view.set(view);
    try {
      localStorage.setItem(VIEW_KEY, view);
    } catch {
      // not kept: the browser refuses storage
    }
  }

  /** A day of the month: its own view. */
  protected openDay(date: string) {
    this.date.set(date);
    this.show('day');
  }

  /** A session: its page, with who comes and who came. */
  protected open(s: CalendarSession) {
    this.router.navigate(this.link(s), { queryParams: this.query(s) });
  }

  protected link(s: CalendarSession): string[] {
    return ['/agenda', s.day, s.id];
  }

  /** the session's business, when the coach's agenda spans several */
  protected query(s: CalendarSession): Record<string, string> {
    return s.business?.id ? { business: s.business.id } : {};
  }

  /** the label of the previous or next button, by view */
  protected step(direction: 'previous' | 'next'): string {
    const view = this.view();
    if (view === 'day') return t(direction === 'previous' ? 'agenda.previous' : 'agenda.next');
    return t(`agenda.${direction}${view === 'week' ? 'Week' : 'Month'}` as Key);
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

  protected dayNumber(date: string): number {
    return Number(date.slice(8));
  }

  protected sessionCount(n: number): string {
    return tp('agenda.sessionCount', n);
  }

  private utc(iso: string): Date {
    const [y, m, d] = iso.split('-').map(Number);
    return new Date(Date.UTC(y, m - 1, d));
  }
}
