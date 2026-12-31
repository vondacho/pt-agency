import { Component, computed, input, output } from '@angular/core';

import { shortDay } from '@pta/webui-kit/calendar';
import { Axis, hasStarted, hoursOf, layoutDay, Placed } from '@pta/webui-kit/schedule';
import { clientOf, describe, isToAssign, isTraining, kindOf, oneTo } from './availability';
import type { Session } from './sessions.service';
import { time } from '../api';
import { t } from '../i18n/i18n';

/** Height of one hour on the week grid, in pixels. */
const HOUR_HEIGHT = 84;
/** Minimum visual duration of a block, in minutes, so its time, title and instructor stay readable. */
const MIN_BLOCK_MINUTES = 45;

interface DayColumn {
  day: string;
  weekday: string;
  date: string;
  isToday: boolean;
  isPast: boolean;
  blocks: Placed<Session>[];
}

/**
 * The sessions of a week on a time grid: one column per day, sessions placed by their start and end time.
 * Selecting a session opens it.
 */
@Component({
  selector: 'pta-week-view',
  templateUrl: './week-view.html',
  styleUrl: './week-view.scss',
})
export class WeekView {
  protected readonly t = t;
  protected readonly time = time;
  protected readonly kind = kindOf;
  protected readonly describe = describe;
  protected readonly client = clientOf;
  protected readonly toAssign = isToAssign;
  readonly days = input.required<string[]>();
  readonly sessions = input.required<Session[]>();
  readonly axis = input.required<Axis>();
  readonly today = input.required<string>();
  /** Minutes since midnight, for the "now" line and started sessions. */
  readonly now = input.required<number>();
  readonly open = output<string>();

  protected readonly hourHeight = HOUR_HEIGHT;
  protected readonly hours = computed(() => hoursOf(this.axis()));
  protected readonly gridHeight = computed(() => this.hours().length * HOUR_HEIGHT);

  protected readonly columns = computed<DayColumn[]>(() =>
    this.days().map(day => {
      const { weekday, day: date } = shortDay(day);
      return {
      day,
      weekday,
      date,
      isToday: day === this.today(),
      isPast: day < this.today(),
      blocks: layoutDay(this.sessions().filter(s => s.day === day), this.axis(), MIN_BLOCK_MINUTES),
      };
    }));

  /** Position of the "now" line on today's column, in pixels, when within the axis. */
  protected readonly nowTop = computed(() => {
    const minutes = this.now() - this.axis().startHour * 60;
    return minutes >= 0 && minutes <= this.hours().length * 60 ? (minutes * HOUR_HEIGHT) / 60 : null;
  });

  protected px(minutes: number): number {
    return (minutes * HOUR_HEIGHT) / 60;
  }

  protected started(session: Session): boolean {
    return hasStarted(session, this.today(), this.now());
  }

  protected seats(session: Session): string {
    if (isTraining(session)) return oneTo(session);
    return session.maxSeats != null ? `${session.bookedSeats}/${session.maxSeats}` : t('agenda.booked', { booked: session.bookedSeats });
  }
}
