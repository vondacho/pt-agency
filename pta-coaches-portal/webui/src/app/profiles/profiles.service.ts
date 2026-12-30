import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { firstValueFrom } from 'rxjs';

import { Exercise, Level } from '../library/library.service';

/** A client's training profile, one version (pta-training's anamnesis). */
export interface Anamnesis {
  customer: string;
  version: number;
  goals: string[];
  level: Level;
  sessionsPerWeek?: number | null;
  minutesPerSession?: number | null;
  equipment: string[];
  conditions: string[];
  injuries?: string | null;
  screening: Record<string, boolean>;
  medications?: string | null;
  notes?: string | null;
  consent: { at: string; text: string };
  submittedAt: string;
  review?: { coach: string; at: string; notes?: string | null } | null;
  doctorFirst: boolean;
  reviewed: boolean;
}

/** How an exercise of the library fits the client. */
export interface Fitting {
  exercise: Exercise;
  suitable: boolean;
  levelOk: boolean;
  equipmentOk: boolean;
  flags: string[];
}

export interface ClientProfile {
  customer: string;
  business: string;
  name?: string | null;
  /** their account is closed: no name any more */
  former?: boolean;
  email?: string | null;
  phone?: string | null;
  /** absent: the client has not filled it in */
  anamnesis?: Anamnesis | null;
  history: Pick<Anamnesis, 'version' | 'submittedAt' | 'review' | 'doctorFirst' | 'reviewed'>[];
  fittings: Fitting[];
}

export interface ToReview {
  customer: string;
  name?: string | null;
  /** their account is closed: no name any more */
  former?: boolean;
  submittedAt: string;
  doctorFirst: boolean;
}

/** What the coach completes, and their notes: an absent value keeps the current one, an empty text clears it. */
export interface Review {
  goals: string[];
  level: Level;
  sessionsPerWeek: number | null;
  minutesPerSession: number | null;
  equipment: string[];
  conditions: string[];
  injuries: string | null;
  medications: string | null;
  notes: string | null;
  reviewNotes: string | null;
  /** the profile the coach read: the review is refused (409) once the client sent another */
  read: Pick<Anamnesis, 'version' | 'submittedAt'>;
}

@Injectable({ providedIn: 'root' })
export class ProfilesService {
  private readonly http = inject(HttpClient);

  toReview(): Promise<ToReview[]> {
    return firstValueFrom(this.http.get<ToReview[]>('/api/profiles/to-review'));
  }

  profile(customer: string, business?: string | null): Promise<ClientProfile> {
    return firstValueFrom(this.http.get<ClientProfile>(`/api/profiles/${customer}`, business ? { params: { business } } : {}));
  }

  review(customer: string, review: Review, business?: string | null): Promise<Anamnesis> {
    return firstValueFrom(this.http.post<Anamnesis>(`/api/profiles/${customer}/review`, review, business ? { params: { business } } : {}));
  }
}
