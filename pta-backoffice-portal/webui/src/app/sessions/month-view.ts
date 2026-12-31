import { Component, computed, input, output } from '@angular/core';
import { RouterLink } from '@angular/router';

import { longDay, shortDay } from '@pta/webui-kit/calendar';
import { hasStarted } from '@pta/webui-kit/schedule';
import { clientOf, describe, isToAssign, kindOf } from './availability';
import type { Session } from './sessions.service';
import { time } from '../api';
import { t, tp } from '../i18n/i18n';

/** Sessions listed in a day cell before "+N more". */
const VISIBLE_PER_DAY = 3;

interface DayCell {
  day: string;
  date: string;
  inMonth: boolean;
  isToday: boolean;
  isPast: boolean;
  sessions: Session[];
  more: number;
  count: number;
}

/**
 * The sessions of a month on a calendar grid, weeks from Monday to Sunday.
 * Selecting a day opens the day view, a session its page.
 */
@Component({
  selector: 'pta-month-view',
  imports: [RouterLink],
  templateUrl: './month-view.html',
  styleUrl: './month-view.scss',
})
export class MonthView {
  protected readonly t = t;
  protected readonly time = time;
  protected readonly kind = kindOf;
  protected readonly describe = describe;
  protected readonly client = clientOf;
  protected readonly toAssign = isToAssign;
  /** Weeks of the grid, from Monday to Sunday. */
  readonly weeks = input.required<string[][]>();
  /** Any day of the displayed month: days of other months are shown dimmed. */
  readonly month = input.required<string>();
  readonly sessions = input.required<Session[]>();
  readonly today = input.required<string>();
  readonly now = input.required<number>();
  /** what is shown, kept from page to page: see SessionsPage */
  readonly show = input<string>();
  readonly open = output<string>();

  protected readonly weekdays = computed(() => this.weeks()[0].map(day => shortDay(day).weekday));

  protected readonly rows = computed<DayCell[][]>(() => {
    const byDay = new Map<string, Session[]>();
    for (const session of [...this.sessions()].sort((a, b) => a.start.localeCompare(b.start))) {
      byDay.set(session.day, [...(byDay.get(session.day) ?? []), session]);
    }
    const month = this.month().slice(0, 7);
    return this.weeks().map(week => week.map(day => {
      const sessions = byDay.get(day) ?? [];
      return {
        day,
        date: shortDay(day).day,
        inMonth: day.startsWith(month),
        isToday: day === this.today(),
        isPast: day < this.today(),
        sessions: sessions.slice(0, VISIBLE_PER_DAY),
        more: Math.max(0, sessions.length - VISIBLE_PER_DAY),
        count: sessions.length,
      };
    }));
  });

  protected dayParams(day: string) {
    return { view: 'day', date: day, show: this.show() };
  }

  protected started(session: Session): boolean {
    return hasStarted(session, this.today(), this.now());
  }

  protected dayLabel(cell: DayCell): string {
    const day = longDay(cell.day);
    return cell.count === 0 ? `${day}: ${t('agenda.noSession')}` : tp('agenda.dayLabel', cell.count, { day });
  }
}
