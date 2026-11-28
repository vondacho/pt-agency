import { HttpClient, httpResource } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { firstValueFrom } from 'rxjs';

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
}

export interface BookingRow {
  participantId: string;
  participantName?: string;
  status: 'DONE' | 'PREBOOKED' | 'WAITING';
  /** When the participant booked: the waiting list is served in that order. */
  bookedAt?: string;
  /** On the waiting list: 1 is the next to get a seat. */
  position?: number;
}

export interface SessionView {
  session: Session;
  articleId: string;
  instructorId?: string;
  venueId?: string;
  note?: string;
  bookings: BookingRow[];
}

export interface SessionInput {
  articleId?: string;
  title: string;
  day: string;
  start: string;
  stop: string;
  location: string;
  minSeats?: number | null;
  maxSeats?: number | null;
  instructorId?: string | null;
  venueId?: string | null;
  note?: string | null;
}

export interface Instructor {
  id: string;
  name: string;
}

export interface Venue {
  id: string;
  name: string;
  address?: string;
}

@Injectable({ providedIn: 'root' })
export class SessionsService {
  private readonly http = inject(HttpClient);

  readonly instructors = httpResource<Instructor[]>(() => '/api/instructors', { defaultValue: [] });
  readonly venues = httpResource<Venue[]>(() => '/api/venues', { defaultValue: [] });
  /** The session articles, to choose a new session's article. */
  readonly articles = httpResource<Article[]>(() => ({ url: '/api/articles', params: { tag: 'SESSION' } }), { defaultValue: [] });

  list(from: string, to: string): Promise<Session[]> {
    return firstValueFrom(this.http.get<Session[]>('/api/sessions', { params: { from, to } }));
  }

  get(id: string): Promise<SessionView> {
    return firstValueFrom(this.http.get<SessionView>(`/api/sessions/${id}`));
  }

  save(id: string | undefined, input: SessionInput): Promise<Session> {
    return firstValueFrom(id
      ? this.http.put<Session>(`/api/sessions/${id}`, input)
      : this.http.post<Session>('/api/sessions', input));
  }

  remove(id: string): Promise<void> {
    return firstValueFrom(this.http.delete<void>(`/api/sessions/${id}`));
  }
}
