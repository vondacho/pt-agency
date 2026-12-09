import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { firstValueFrom, map } from 'rxjs';

export type Level = 'BEGINNER' | 'INTERMEDIATE' | 'ADVANCED';

/** The words the profile is written with (pta-training's vocabulary). */
export interface TrainingVocabulary {
  levels: Level[];
  goals: string[];
  equipment: string[];
  contraindications: string[];
  questions: string[];
}

/** What the participant answers. */
export interface TrainingAnswers {
  goals: string[];
  level: Level;
  sessionsPerWeek: number | null;
  minutesPerSession: number | null;
  equipment: string[];
  conditions: string[];
  injuries: string | null;
  screening: Record<string, boolean>;
  medications: string | null;
  notes: string | null;
}

/** Their profile as kept: a version, its consent, whether their coach reviewed it. */
export interface TrainingProfile extends TrainingAnswers {
  version: number;
  consent: { at: string; text: string };
  submittedAt: string;
  review?: { at: string } | null;
  reviewed: boolean;
  doctorFirst: boolean;
}

@Injectable({ providedIn: 'root' })
export class TrainingProfileService {
  private readonly http = inject(HttpClient);

  vocabulary(): Promise<TrainingVocabulary> {
    return firstValueFrom(this.http.get<TrainingVocabulary>('/api/me/training-profile/vocabulary'));
  }

  /** Theirs; null when they have none yet. */
  get(): Promise<TrainingProfile | null> {
    return firstValueFrom(this.http.get<TrainingProfile | null>('/api/me/training-profile', { observe: 'response' })
      .pipe(map(r => (r.status === 204 ? null : r.body))));
  }

  submit(answers: TrainingAnswers, consent: boolean): Promise<TrainingProfile> {
    return firstValueFrom(this.http.put<TrainingProfile>('/api/me/training-profile', { ...answers, consent },
      { headers: { 'X-PTA-Request': '1' } }));
  }

  erase(): Promise<void> {
    return firstValueFrom(this.http.delete<void>('/api/me/training-profile', { headers: { 'X-PTA-Request': '1' } }));
  }
}
