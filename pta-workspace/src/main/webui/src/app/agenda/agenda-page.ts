import { Component, computed, inject, resource, signal } from '@angular/core';
import { RouterLink } from '@angular/router';

import { day, plusDays, problemDetail, time, today } from '../api';
import { Key, t, tp } from '../i18n/i18n';
import { AgendaService, AgendaSession, Attendance, Participant } from './agenda.service';

/** The coach's day: their sessions in order, each with who comes and how to reach them; the days before and after. */
@Component({
  selector: 'pta-agenda-page',
  imports: [RouterLink],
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
  /** the day spans several businesses: each session says whose it is */
  protected readonly several = computed(() => (this.agenda.hasValue() ? this.agenda.value().businesses?.length ?? 0 : 0) > 1);

  /** what the coach told since the day was loaded, by session and participant */
  private readonly told = signal<Record<string, Attendance | null>>({});
  protected readonly saving = signal<string | null>(null);
  protected readonly error = signal<string | null>(null);

  protected day = day;
  protected readonly t = t;
  protected time = time;

  protected move(offset: number) {
    this.date.set(offset === 0 ? today() : plusDays(this.date(), offset));
    this.told.set({});
    this.error.set(null);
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

  protected seats(s: AgendaSession): string {
    if (s.format) return s.people && s.people > 1 ? tp('agenda.people', s.people) : t('agenda.oneToOne');
    return s.maxSeats == null ? t('agenda.booked', { n: s.bookedSeats }) : `${s.bookedSeats} / ${s.maxSeats}`;
  }

  protected where(s: AgendaSession): string {
    const known = ['HOME', 'GYM', 'OUTDOOR', 'REMOTE'];
    const format = s.format && known.includes(s.format) ? t(`formats.${s.format}` as Key) : s.format;
    return s.format ? `${format} · ${s.location}` : s.location;
  }

  protected status(p: Participant): string {
    return t(p.status === 'WAITING' ? 'agenda.statusWaiting' : p.status === 'PREBOOKED' ? 'agenda.statusPrebooked' : 'agenda.statusBooked');
  }
}
