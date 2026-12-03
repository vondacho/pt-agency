import { Component, computed, inject, resource, signal } from '@angular/core';

import { day, plusDays, time, today } from '../api';
import { AgendaService, AgendaSession, Participant } from './agenda.service';

/** The coach's day: their sessions in order, each with who comes and how to reach them; the days before and after. */
@Component({
  selector: 'pta-agenda-page',
  templateUrl: './agenda-page.html',
})
export class AgendaPage {
  private readonly service = inject(AgendaService);

  protected readonly date = signal(today());
  protected readonly isToday = computed(() => this.date() === today());
  protected readonly agenda = resource({
    params: () => ({ day: this.date() }),
    loader: ({ params }) => this.service.day(params.day),
  });
  protected readonly sessions = computed(() => (this.agenda.hasValue() ? this.agenda.value().sessions : []));

  protected day = day;
  protected time = time;

  protected move(offset: number) {
    this.date.set(offset === 0 ? today() : plusDays(this.date(), offset));
  }

  protected seats(s: AgendaSession): string {
    if (s.format) return s.people && s.people > 1 ? `${s.people} people` : 'One-to-one';
    return s.maxSeats == null ? `${s.bookedSeats} booked` : `${s.bookedSeats} / ${s.maxSeats}`;
  }

  protected where(s: AgendaSession): string {
    const formats: Record<string, string> = { HOME: 'At home', GYM: 'In the gym', OUTDOOR: 'Outdoors', REMOTE: 'Online' };
    return s.format ? `${formats[s.format] ?? s.format} · ${s.location}` : s.location;
  }

  protected status(p: Participant): string {
    return p.status === 'WAITING' ? 'Waiting list' : p.status === 'PREBOOKED' ? 'Pass, to confirm' : 'Booked';
  }
}
