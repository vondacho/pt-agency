import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { firstValueFrom } from 'rxjs';

export type Texts = Partial<Record<string, string>>;

/** An exercise as the client follows it. */
export interface ProgramExercise {
  id: string;
  name: Texts;
  description?: Texts | null;
  instructions?: Texts | null;
  videoUrl?: string | null;
  pictures?: { name: string }[];
}

/** An exercise and what to do: sets of reps, or of seconds. */
export interface Block {
  exercise: string;
  sets: number;
  reps?: number | null;
  seconds?: number | null;
  load?: string | null;
  tempo?: string | null;
  restSeconds?: number | null;
  notes?: string | null;
}

/** A programme the participant follows: its sessions repeat over its weeks. */
export interface Program {
  id: string;
  title: string;
  notes?: string | null;
  weeks: number;
  start?: string | null;
  updatedAt: string;
  sessions: { name: string; notes?: string | null; blocks: Block[] }[];
  exercises: Record<string, ProgramExercise>;
}

@Injectable({ providedIn: 'root' })
export class ProgramsService {
  private readonly http = inject(HttpClient);

  mine(): Promise<Program[]> {
    return firstValueFrom(this.http.get<Program[]>('/api/me/programs'));
  }
}

/** The text in the language, else in the first language it has. */
export function inLang(texts: Texts | null | undefined, lang: string): string {
  if (!texts) return '';
  return texts[lang] ?? Object.values(texts).find(v => !!v) ?? '';
}

export function pictureUrl(exercise: string, picture: { name: string }): string {
  return `/api/me/programs/exercises/${exercise}/pictures/${encodeURIComponent(picture.name)}`;
}
