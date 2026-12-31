import { Component, computed, inject, resource, signal } from '@angular/core';
import { ActivatedRoute, RouterLink } from '@angular/router';

import { day, problemDetail, time } from '../api';
import { t } from '../i18n/i18n';
import { bookingStatus, seats, where } from './agenda-format';
import { MapToggle } from '@pta/webui-kit/map/map-toggle';
import type { Pin } from '@pta/webui-kit/map/venue-map';
import { SortHeader, Sorting } from '@pta/webui-kit/sort';
import { AgendaService, AgendaSession, Attendance, Participant } from './agenda.service';
import { SessionEquipmentPanel } from './session-equipment';

/**
 * One of the coach's sessions, opened from the agenda: who comes and how to reach them, their notes; once it has
 * started, who came. The session is read from the coach's day (/api/agenda?day=), in its business.
 */
@Component({
  selector: 'pta-agenda-session-page',
  imports: [MapToggle, RouterLink, SessionEquipmentPanel, SortHeader],
  templateUrl: './agenda-session-page.html',
})
export class AgendaSessionPage {
  private readonly service = inject(AgendaService);
  private readonly params = inject(ActivatedRoute).snapshot;

  protected readonly date = this.params.paramMap.get('day')!;
  private readonly id = this.params.paramMap.get('session')!;
  private readonly business = this.params.queryParamMap.get('business');

  protected readonly agenda = resource({
    params: () => ({ day: this.date }),
    loader: ({ params }) => this.service.day(params.day),
  });
  protected readonly session = computed<AgendaSession | null>(() => {
    if (!this.agenda.hasValue()) return null;
    return this.agenda.value().sessions.find(s => s.id === this.id && (!this.business || !s.business || s.business.id === this.business)) ?? null;
  });
  /** The venue on the map, when it is placed. */
  protected readonly pins = computed((): Pin[] => {
    const venue = this.session()?.venue;
    return venue?.position ? [{ id: 'venue', name: venue.name, ...venue.position }] : [];
  });
  protected readonly sorting = new Sorting<Participant>('participants', {
    participant: (p) => p.name, booking: (p) => p.status, contact: (p) => p.email || p.phone, notes: (p) => p.notes,
  });
  protected readonly participants = computed(() => this.sorting.sort(this.session()?.participants ?? []));
  /** the coach's agenda spans several businesses: the session says whose it is */
  protected readonly several = computed(() => (this.agenda.hasValue() ? this.agenda.value().businesses?.length ?? 0 : 0) > 1);

  /** what the coach told since the session was loaded, by participant */
  private readonly told = signal<Record<string, Attendance | null>>({});
  protected readonly saving = signal<string | null>(null);
  protected readonly error = signal<string | null>(null);

  protected day = day;
  protected readonly t = t;
  protected time = time;
  protected readonly seats = seats;
  protected readonly where = where;
  protected readonly status = bookingStatus;

  /** Whether the participant came: what the coach just told, else what was recorded. */
  protected attendance(p: Participant): Attendance | null {
    const told = this.told();
    return p.id in told ? told[p.id] : p.attendance ?? null;
  }

  /** Can be told: a started session, a participant who had a seat. */
  protected tellable(s: AgendaSession, p: Participant): boolean {
    return s.started && p.status !== 'WAITING';
  }

  /** Tells whether the participant came; telling the same again clears it. */
  protected async tell(s: AgendaSession, p: Participant, attendance: Attendance) {
    const value = this.attendance(p) === attendance ? null : attendance;
    this.saving.set(p.id);
    this.error.set(null);
    try {
      const recorded = await this.service.attendance(s.id, p.id, value, s.business?.id);
      this.told.update(told => ({ ...told, [p.id]: recorded }));
    } catch (e) {
      this.error.set(problemDetail(e));
    } finally {
      this.saving.set(null);
    }
  }

  /** e.g. "2 came · 1 no-show · 1 to tell" for a started session */
  protected summary(s: AgendaSession): string {
    const seated = s.participants.filter(p => p.status !== 'WAITING');
    const came = seated.filter(p => this.attendance(p) === 'ATTENDED').length;
    const missed = seated.filter(p => this.attendance(p) === 'NO_SHOW').length;
    const open = seated.length - came - missed;
    return [t('agenda.summaryCame', { n: came }), t('agenda.summaryNoShow', { n: missed }),
      ...(open > 0 ? [t('agenda.summaryOpen', { n: open })] : [])].join(' · ');
  }
}
