import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { firstValueFrom } from 'rxjs';

export type Attendance = 'ATTENDED' | 'NO_SHOW';

export interface Participant {
  id: string;
  /** absent when pta-customer cannot tell */
  name?: string | null;
  /** their account is closed: no name any more */
  former?: boolean;
  status: 'DONE' | 'PREBOOKED' | 'WAITING';
  /** whether they came, once the coach told */
  attendance?: Attendance | null;
  email?: string | null;
  phone?: string | null;
  notes?: string | null;
}

/** A business the coach works for. */
export interface BusinessRef {
  id: string;
  name: string;
}

/** One of the business's venues. */
export interface Venue {
  name: string;
  address?: string | null;
  accessNotes?: string | null;
  /** the business's own link to a map */
  mapUrl?: string | null;
  position?: { latitude: number; longitude: number } | null;
  /** ISO code: a map covers some countries only */
  country?: string | null;
}

export interface AgendaSession {
  id: string;
  /** the business the session is of: the coach's agenda spans every business they coach for */
  business?: BusinessRef | null;
  title: string;
  start: string;
  stop: string;
  location: string;
  minSeats?: number | null;
  maxSeats?: number | null;
  bookedSeats: number;
  waitlisted: number;
  confirmed: boolean;
  /** an appointment's format (HOME, GYM, OUTDOOR, REMOTE…); absent for a class */
  format?: string | null;
  people?: number | null;
  meetingUrl?: string | null;
  /** has started: the coach can tell who came */
  started: boolean;
  participants: Participant[];
  /** absent for a remote session, a home visit or another place */
  venue?: Venue | null;
}

export interface Agenda {
  day: string;
  instructor?: { id: string; name: string } | null;
  /** the businesses the coach leads sessions for */
  businesses?: (BusinessRef & { instructor?: { id: string; name: string } | null })[];
  sessions: AgendaSession[];
}

/** A session of the week or month views: what it is, without who comes. */
export interface CalendarSession {
  id: string;
  business?: BusinessRef | null;
  day: string;
  title: string;
  start: string;
  stop: string;
  location: string;
  minSeats?: number | null;
  maxSeats?: number | null;
  bookedSeats: number;
  waitlisted: number;
  confirmed: boolean;
  format?: string | null;
  people?: number | null;
}

/** The coach's sessions over several days (a week, a month's six weeks), across their businesses. */
export interface Calendar {
  from: string;
  to: string;
  businesses?: (BusinessRef & { instructor?: { id: string; name: string } | null })[];
  sessions: CalendarSession[];
}

/** The equipment a session needs for those who booked, and the kinds the business has. */
export interface SessionEquipment {
  needed: { id: string; name: string; quantity: number }[];
  kinds: { id: string; name: string }[];
}

/** Equipment found damaged or missing in a session. */
export interface EquipmentReport {
  equipment: string;
  problem: 'DAMAGED' | 'MISSING';
  quantity: number;
  note: string;
}

@Injectable({ providedIn: 'root' })
export class AgendaService {
  private readonly http = inject(HttpClient);

  day(day: string): Promise<Agenda> {
    return firstValueFrom(this.http.get<Agenda>('/api/agenda', { params: { day } }));
  }

  calendar(from: string, to: string): Promise<Calendar> {
    return firstValueFrom(this.http.get<Calendar>('/api/agenda/calendar', { params: { from, to } }));
  }

  equipment(session: string, business?: string | null): Promise<SessionEquipment> {
    return firstValueFrom(this.http.get<SessionEquipment>(`/api/agenda/sessions/${session}/equipment`, business ? { params: { business } } : {}));
  }

  report(session: string, report: EquipmentReport, business?: string | null): Promise<unknown> {
    return firstValueFrom(this.http.post(`/api/agenda/sessions/${session}/equipment-reports`, report, business ? { params: { business } } : {}));
  }

  /** Tells whether the participant came (null: not told); answers what is recorded. */
  async attendance(session: string, participant: string, attendance: Attendance | null,
                   business?: string | null): Promise<Attendance | null> {
    const recorded = await firstValueFrom(this.http.put<{ attendance?: Attendance | null }>(
      `/api/agenda/sessions/${session}/participants/${participant}/attendance`, { attendance },
      business ? { params: { business } } : {}));
    return recorded.attendance ?? null;
  }
}
