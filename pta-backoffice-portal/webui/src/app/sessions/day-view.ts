import { Component, computed, input, output } from '@angular/core';

import { time } from '../api';
import { t } from '../i18n/i18n';
import { availabilityLabel, clientOf, isToAssign, isTraining, kindOf, oneTo, placeOf } from './availability';
import { Axis, hasStarted, hoursOf, layoutDay } from '@pta/webui-kit/schedule';
import type { Session } from './sessions.service';

/** Height of one hour on the day grid, in pixels. */
const HOUR_HEIGHT = 120;
/** Minimum visual duration of a block, in minutes, so its details fit. */
const MIN_BLOCK_MINUTES = 45;

/** The sessions of one day on a time axis, with their seats and who leads them. Selecting a session opens it. */
@Component({
  selector: 'pta-day-view',
  templateUrl: './day-view.html',
  styleUrl: './day-view.scss',
})
export class DayView {
  protected readonly t = t;
  protected readonly time = time;
  protected readonly kind = kindOf;
  protected readonly label = availabilityLabel;
  protected readonly client = clientOf;
  protected readonly place = placeOf;
  protected readonly toAssign = isToAssign;
  readonly day = input.required<string>();
  /** Sessions of the day (others are ignored). */
  readonly sessions = input.required<Session[]>();
  readonly axis = input.required<Axis>();
  readonly today = input.required<string>();
  /** Minutes since midnight, for the "now" line and started sessions. */
  readonly now = input.required<number>();
  readonly open = output<string>();

  protected readonly hourHeight = HOUR_HEIGHT;
  protected readonly hours = computed(() => hoursOf(this.axis()));
  protected readonly gridHeight = computed(() => this.hours().length * HOUR_HEIGHT);
  protected readonly daySessions = computed(() => this.sessions().filter(s => s.day === this.day()));
  protected readonly blocks = computed(() => layoutDay(this.daySessions(), this.axis(), MIN_BLOCK_MINUTES));

  protected readonly nowTop = computed(() => {
    const minutes = this.now() - this.axis().startHour * 60;
    return this.day() === this.today() && minutes >= 0 && minutes <= this.hours().length * 60 ? (minutes * HOUR_HEIGHT) / 60 : null;
  });

  protected px(minutes: number): number {
    return (minutes * HOUR_HEIGHT) / 60;
  }

  protected started(session: Session): boolean {
    return hasStarted(session, this.today(), this.now());
  }

  protected seats(session: Session): string {
    if (isTraining(session)) return oneTo(session);
    const { bookedSeats, maxSeats, minSeats } = session;
    const booked = maxSeats != null ? t('agenda.bookedOf', { booked: bookedSeats, max: maxSeats }) : t('agenda.booked', { booked: bookedSeats });
    return minSeats && minSeats > 1 ? `${booked} · ${t('agenda.min', { n: minSeats })}` : booked;
  }
}
