import { Component, computed, DestroyRef, effect, inject, input, resource, signal } from '@angular/core';
import { Router, RouterLink } from '@angular/router';

import { EquipmentService } from '../equipment/equipment.service';
import { Key, t, tp } from '../i18n/i18n';
import { addMonths, isIsoDate, longDay, monthLabel, monthWeeks, nowMinutes, periodLabel, shortDay, weekDays } from '@pta/webui-kit/calendar';
import { addDays, today } from '@pta/webui-kit/dates';
import { DayView } from './day-view';
import { MonthView } from './month-view';
import { axisFor } from '@pta/webui-kit/schedule';
import { isToAssign, isTraining } from './availability';
import { SessionsList } from './sessions-list';
import { Session, SessionsService } from './sessions.service';
import { WeekView } from './week-view';

export type View = 'month' | 'week' | 'day' | 'list';
/** Everything, the classes the business plans, or the personal trainings clients book. */
export type Show = 'all' | 'classes' | 'trainings';
type Unit = 'month' | 'week' | 'day';

/** Below this width the week grid is not readable: the day view (with its week strip) is shown instead. */
const NARROW = '(max-width: 719px)';

/**
 * The agenda, as customers see it on the site: a month calendar, a week on a time grid, or one day with more on each
 * session; and the week as a list, where sessions without an instructor are given one. Choosing a session opens it.
 * The view lives in the URL (`?view=month|week|day|list&date=YYYY-MM-DD`), and what is shown (`&show=classes|trainings`).
 */
@Component({
  selector: 'pta-sessions-page',
  imports: [RouterLink, MonthView, WeekView, DayView, SessionsList],
  templateUrl: './sessions-page.html',
  styleUrl: './sessions-page.scss',
})
export class SessionsPage {
  private readonly service = inject(SessionsService);
  private readonly equipment = inject(EquipmentService);
  private readonly router = inject(Router);
  protected readonly t = t;
  protected readonly tp = tp;

  /** `week` (default), `month`, `day` or `list`. */
  readonly view = input<string>();
  /** Any day of the month or week to show, or the day to show. */
  readonly date = input<string>();
  /** `classes` or `trainings`; everything otherwise. */
  readonly show = input<string>();

  protected readonly today = today();
  protected readonly now = signal(nowMinutes());
  protected readonly narrow = signal(matches(NARROW));

  protected readonly selected = computed(() => {
    const date = this.date();
    return isIsoDate(date) ? date : this.today;
  });
  protected readonly effectiveView = computed<View>(() => {
    const view = this.view();
    if (view === 'month' || view === 'day' || view === 'list') return view;
    return this.narrow() ? 'day' : 'week';
  });
  protected readonly views = computed<View[]>(() => (this.narrow() ? ['month', 'day', 'list'] : ['month', 'week', 'day', 'list']));
  /** What the arrows move by: the list shows a week. */
  protected readonly unit = computed<Unit>(() => {
    const view = this.effectiveView();
    return view === 'list' ? 'week' : view;
  });
  protected readonly shows: Show[] = ['all', 'classes', 'trainings'];
  protected readonly shown = computed<Show>(() => {
    const show = this.show();
    return show === 'classes' || show === 'trainings' ? show : 'all';
  });
  protected readonly days = computed(() => weekDays(this.selected()));
  protected readonly weeks = computed(() => monthWeeks(this.selected()));
  protected readonly period = computed(() => {
    if (this.effectiveView() === 'month') {
      const weeks = this.weeks();
      return { from: weeks[0][0], to: weeks[weeks.length - 1][6] };
    }
    return { from: this.days()[0], to: this.days()[6] };
  }, { equal: (a, b) => a.from === b.from && a.to === b.to });

  protected readonly sessions = resource({
    params: () => this.period(),
    loader: ({ params }) => this.service.list(params.from, params.to),
  });
  /** what the equipment lacks: the sessions show without it when it cannot be told */
  private readonly shortages = resource({
    params: () => this.period(),
    loader: ({ params }) => this.equipment.shortages(params.from, params.to),
  });
  protected readonly all = computed((): Session[] => {
    const show = this.shown();
    const sessions = (this.sessions.hasValue() ? this.sessions.value() : []).filter(s => show === 'all' || isTraining(s) === (show === 'trainings'));
    const short = new Map<string, string[]>();
    for (const s of this.shortages.hasValue() ? this.shortages.value() : []) short.set(s.session, [...short.get(s.session) ?? [], `${s.name}: ${s.missing}`]);
    return short.size ? sessions.map(s => short.has(s.id) ? { ...s, short: short.get(s.id)!.join(', ') } : s) : sessions;
  });
  protected readonly toAssign = computed(() => this.all().filter(isToAssign).length);
  /** in the list, only the sessions without an instructor; kept from week to week */
  protected readonly onlyToAssign = signal(false);

  /** One time axis for the whole week, so it stays put while moving between days. */
  protected readonly axis = computed(() => axisFor(this.all()));

  protected readonly title = computed(() => {
    switch (this.unit()) {
      case 'month': return monthLabel(this.selected());
      case 'week': return periodLabel(this.period().from, this.period().to);
      case 'day': return longDay(this.selected());
    }
  });

  protected readonly strip = computed(() =>
    this.days().map(day => {
      const { weekday, day: date } = shortDay(day);
      return {
        day, weekday, date,
        count: this.all().filter(s => s.day === day).length,
        isToday: day === this.today, isPast: day < this.today, isSelected: day === this.selected(),
      };
    }));

  protected readonly previous = computed(() => this.step(-1));
  protected readonly next = computed(() => this.step(1));
  protected readonly isCurrent = computed(() => {
    switch (this.unit()) {
      case 'month': return this.selected().slice(0, 7) === this.today.slice(0, 7);
      case 'week': return this.days().includes(this.today);
      case 'day': return this.selected() === this.today;
    }
  });
  protected readonly viewLabels = { month: 'agenda.month', week: 'agenda.week', day: 'agenda.day', list: 'agenda.list' } as const satisfies Record<View, Key>;
  protected readonly showLabels = { all: 'training.all', classes: 'training.classes', trainings: 'training.trainings' } as const satisfies Record<Show, Key>;
  protected readonly currentLabels = { month: 'agenda.thisMonth', week: 'agenda.thisWeek', day: 'agenda.today' } as const satisfies Record<Unit, Key>;
  protected readonly chooseLabels = { month: 'agenda.choose.month', week: 'agenda.choose.week', day: 'agenda.choose.day' } as const satisfies Record<Unit, Key>;
  protected readonly previousLabels = { month: 'agenda.previous.month', week: 'agenda.previous.week', day: 'agenda.previous.day' } as const satisfies Record<Unit, Key>;
  protected readonly nextLabels = { month: 'agenda.next.month', week: 'agenda.next.week', day: 'agenda.next.day' } as const satisfies Record<Unit, Key>;

  constructor() {
    const destroyRef = inject(DestroyRef);
    // a session's page comes back here
    effect(() => this.service.lastView.set({ view: this.view(), date: this.date(), show: this.show() }));
    // keep the "now" line and the started sessions up to date
    const timer = setInterval(() => this.now.set(nowMinutes()), 60_000);
    destroyRef.onDestroy(() => clearInterval(timer));
    // follow the viewport across the narrow breakpoint
    const query = typeof window !== 'undefined' && typeof window.matchMedia === 'function' ? window.matchMedia(NARROW) : null;
    if (query) {
      const listener = (e: MediaQueryListEvent) => this.narrow.set(e.matches);
      query.addEventListener('change', listener);
      destroyRef.onDestroy(() => query.removeEventListener('change', listener));
    }
  }

  private step(direction: 1 | -1): string {
    switch (this.unit()) {
      case 'month': return addMonths(this.selected(), direction);
      case 'week': return addDays(this.selected(), 7 * direction);
      case 'day': return addDays(this.selected(), direction);
    }
  }

  protected params(view: View, date: string, show: Show = this.shown()) {
    return { view, date, show: show === 'all' ? undefined : show };
  }

  protected open(session: string) {
    void this.router.navigate(['/sessions', session]);
  }

  protected showToAssign() {
    this.onlyToAssign.set(true);
    void this.router.navigate(['/sessions'], { queryParams: this.params('list', this.selected()) });
  }
}

function matches(query: string): boolean {
  return typeof window !== 'undefined' && typeof window.matchMedia === 'function' && window.matchMedia(query).matches;
}
