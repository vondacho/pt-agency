import { HttpClient, httpResource } from '@angular/common/http';
import { inject, Injectable, signal } from '@angular/core';
import { firstValueFrom } from 'rxjs';

import { askingIfBusy } from './busy';
import { Venue } from '../venues/venues.service';
import { Article } from '../articles/articles.service';

export interface Session {
  id: string;
  title: string;
  day: string;
  start: string;
  stop: string;
  location: string;
  minSeats?: number | null;
  maxSeats?: number | null;
  bookedSeats: number;
  availableSeats?: number | null;
  waitlisted: number;
  confirmed: boolean;
  instructor?: string;
  /** the series it was scheduled with, if any */
  series?: string | null;
  /** the equipment it will lack if it is full, in words ("Mats: 3") */
  short?: string;
  /** of a personal training only: where it takes place, and how many train together */
  format?: Format;
  people?: number;
  /** its client is paying for it: until when the slot is kept */
  heldUntil?: string | null;
  /** whose it is; no name: not known now, or {@code clientFormer}: the owner's to know */
  client?: string;
  clientName?: string;
  clientFormer?: boolean;
  /** no e-mail address: they are to be called */
  clientUnreachable?: boolean;
}

export type Format = 'HOME' | 'REMOTE' | 'GYM';

export interface BookingRow {
  participantId: string;
  participantName?: string;
  /** their account is closed: who they were is the owner's to know */
  former?: boolean;
  status: 'DONE' | 'PREBOOKED' | 'WAITING';
  /** When the participant booked: the waiting list is served in that order. */
  bookedAt?: string;
  /** On the waiting list: 1 is the next to get a seat. */
  position?: number;
  /** no e-mail address: they are to be called */
  unreachable?: boolean;
}

export interface SessionView {
  session: Session;
  articleId: string;
  instructorId?: string;
  venueId?: string;
  venueName?: string;
  note?: string;
  bookings: BookingRow[];
  /** the later sessions of its series, in order; none when it is alone */
  following?: Following[];
}

export interface Following {
  id: string;
  day: string;
  /** booked, pre-booked or waiting */
  booked: number;
}

export interface SessionInput {
  articleId?: string;
  title: string;
  day: string;
  start: string;
  stop: string;
  /** left out: the venue's name */
  location: string | null;
  minSeats?: number | null;
  maxSeats?: number | null;
  instructorId?: string | null;
  venueId?: string | null;
  note?: string | null;
  /** to the clients, in the e-mail telling them that it moves */
  word?: string | null;
}

/** An instructor free for a session, as the priority policy orders them. */
export interface Candidate {
  id: string;
  name: string;
  /** by staff, for this class: 1 to 5; null: not rated */
  rating?: number | null;
  /** those they already lead in the week */
  sessions: number;
}

export interface Proposal {
  session: string;
  candidates: Candidate[];
}

export interface Instructor {
  id: string;
  name: string;
}

@Injectable({ providedIn: 'root' })
export class SessionsService {
  private readonly http = inject(HttpClient);

  /** The agenda as it was last shown: where a session's page comes back to. */
  readonly lastView = signal<{ view?: string; date?: string; show?: string }>({});
  readonly instructors = httpResource<Instructor[]>(() => '/api/instructors', { defaultValue: [] });
  readonly venues = httpResource<Venue[]>(() => '/api/venues', { defaultValue: [] });
  /** The session articles, to choose a new session's article. */
  readonly articles = httpResource<Article[]>(() => ({ url: '/api/articles', params: { tag: 'SESSION' } }), { defaultValue: [] });

  list(from: string, to: string): Promise<Session[]> {
    return firstValueFrom(this.http.get<Session[]>('/api/sessions', { params: { from, to } }));
  }

  /** For each session without an instructor: those free then, the best one first. */
  proposals(from: string, to: string): Promise<Proposal[]> {
    return firstValueFrom(this.http.get<Proposal[]>('/api/sessions/proposals', { params: { from, to } }));
  }

  get(id: string): Promise<SessionView> {
    return firstValueFrom(this.http.get<SessionView>(`/api/sessions/${id}`));
  }

  /** Schedules the session on each of the days, as a series: all of them, or none. Null: given up, see {@link askingIfBusy}. */
  saveSeries(input: SessionInput, days: string[]): Promise<Session[] | null> {
    return askingIfBusy(evenIfBusy => firstValueFrom(
      this.http.post<Session[]>('/api/sessions/series', { ...input, day: undefined, days }, { params: { evenIfBusy } })));
  }

  /** Gives the session its instructor; {@code following}: the later ones of its series too. The sessions changed; null: given
   * up. {@code word}: to the client of a personal training, in the e-mail telling them. */
  assign(id: string, instructorId: string, following: boolean, word?: string | null): Promise<Session[] | null> {
    return askingIfBusy(evenIfBusy => firstValueFrom(
      this.http.put<Session[]>(`/api/sessions/${id}/instructor`, word ? { instructorId, word } : { instructorId }, { params: { following, evenIfBusy } })));
  }

  /** {@code following}: what changes also changes in the later sessions of its series. Null: given up. */
  save(id: string | undefined, input: SessionInput, following = false): Promise<Session | null> {
    return askingIfBusy(evenIfBusy => firstValueFrom(id
      ? this.http.put<Session>(`/api/sessions/${id}`, input, { params: { following, evenIfBusy } })
      : this.http.post<Session>('/api/sessions', input, { params: { evenIfBusy } })));
  }

  /** {@code word}: to the clients, in the e-mail telling them. */
  cancel(id: string, following: boolean, word: string | null): Promise<void> {
    return firstValueFrom(this.http.post<void>(`/api/sessions/${id}/cancellation`, { word }, { params: { following } }));
  }
}
