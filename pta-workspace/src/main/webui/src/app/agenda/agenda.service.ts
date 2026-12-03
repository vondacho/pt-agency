import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { firstValueFrom } from 'rxjs';

export interface Participant {
  id: string;
  /** absent when pta-customer cannot tell */
  name?: string | null;
  status: 'DONE' | 'PREBOOKED' | 'WAITING';
  email?: string | null;
  phone?: string | null;
  notes?: string | null;
}

export interface AgendaSession {
  id: string;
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
  participants: Participant[];
}

export interface Agenda {
  day: string;
  instructor?: { id: string; name: string } | null;
  sessions: AgendaSession[];
}

@Injectable({ providedIn: 'root' })
export class AgendaService {
  private readonly http = inject(HttpClient);

  day(day: string): Promise<Agenda> {
    return firstValueFrom(this.http.get<Agenda>('/api/agenda', { params: { day } }));
  }
}
