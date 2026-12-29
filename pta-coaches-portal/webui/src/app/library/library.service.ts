import { HttpClient, HttpParams } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { firstValueFrom } from 'rxjs';

/** The languages exercises are written in. */
export type ExerciseLang = 'fr' | 'en' | 'de' | 'es' | 'pt';
export type Texts = Partial<Record<ExerciseLang, string>>;

export type Level = 'BEGINNER' | 'INTERMEDIATE' | 'ADVANCED';
export type Visibility = 'PRIVATE' | 'SHARED' | 'FOR_SALE';

/** The words exercises are described with (pta-training's vocabulary). */
export interface Vocabulary {
  levels: Level[];
  muscles: string[];
  patterns: string[];
  equipment: string[];
  goals: string[];
  contraindications: string[];
  visibilities: Visibility[];
  languages: ExerciseLang[];
}

export interface Picture {
  name: string;
  contentType: string;
  size: number;
}

/** What a coach writes about an exercise. */
export interface ExerciseInput {
  name: Texts;
  description: Texts;
  instructions: Texts;
  videoUrl: string | null;
  level: Level;
  muscles: string[];
  patterns: string[];
  equipment: string[];
  goals: string[];
  contraindications: string[];
  visibility: Visibility;
}

export interface Exercise extends ExerciseInput {
  id: string;
  author: string;
  pictures: Picture[];
  updatedAt: string;
  /** The business whose it is, when used as it shares it (read only); absent: the library's own. */
  owner?: string | null;
  ownerName?: string | null;
  /** The business it was copied from. */
  copiedFrom?: string | null;
  copiedFromName?: string | null;
  /** Bought in a pack of its owner's: kept in the library, read only. */
  licensed?: boolean;
}

/** An exercise another business shares, with whether the library already uses it or holds a copy of it. */
export interface Offer extends Exercise {
  owner: string;
  used: boolean;
  copied: boolean;
}

/** What the library is searched by; empty criteria keep every exercise. */
export interface Search {
  q?: string;
  level?: Level | '';
  equipment?: string[];
  muscle?: string;
  goal?: string;
  visibility?: Visibility | '';
}

@Injectable({ providedIn: 'root' })
export class LibraryService {
  private readonly http = inject(HttpClient);

  vocabulary(): Promise<Vocabulary> {
    return firstValueFrom(this.http.get<Vocabulary>('/api/library/vocabulary'));
  }

  find(search: Search): Promise<Exercise[]> {
    let params = new HttpParams();
    for (const [key, value] of Object.entries(search)) {
      if (Array.isArray(value)) value.forEach(v => (params = params.append(key, v)));
      else if (value) params = params.set(key, value);
    }
    return firstValueFrom(this.http.get<Exercise[]>('/api/library/exercises', { params }));
  }

  create(exercise: ExerciseInput): Promise<Exercise> {
    return firstValueFrom(this.http.post<Exercise>('/api/library/exercises', exercise));
  }

  change(id: string, exercise: ExerciseInput): Promise<Exercise> {
    return firstValueFrom(this.http.put<Exercise>(`/api/library/exercises/${id}`, exercise));
  }

  remove(id: string): Promise<void> {
    return firstValueFrom(this.http.delete<void>(`/api/library/exercises/${id}`));
  }

  /** What other businesses share. */
  marketplace(search: Search): Promise<Offer[]> {
    let params = new HttpParams();
    for (const [key, value] of Object.entries(search)) {
      if (key === 'visibility') continue;
      if (Array.isArray(value)) value.forEach(v => (params = params.append(key, v)));
      else if (value) params = params.set(key, value);
    }
    return firstValueFrom(this.http.get<Offer[]>('/api/marketplace', { params }));
  }

  /** Uses a shared exercise as it is. */
  use(id: string): Promise<Exercise> {
    return firstValueFrom(this.http.post<Exercise>(`/api/marketplace/${id}/use`, null));
  }

  /** Copies a shared exercise as the library's own. */
  copy(id: string): Promise<Exercise> {
    return firstValueFrom(this.http.post<Exercise>(`/api/marketplace/${id}/copy`, null));
  }

  addPicture(id: string, file: File): Promise<Picture> {
    return firstValueFrom(this.http.post<Picture>(`/api/library/exercises/${id}/pictures`, file,
      { headers: { 'Content-Type': file.type } }));
  }

  removePicture(id: string, name: string): Promise<void> {
    return firstValueFrom(this.http.delete<void>(`/api/library/exercises/${id}/pictures/${name}`));
  }
}

/** The picture's address in the workspace. */
export function pictureUrl(exercise: Pick<Exercise, 'id'>, picture: Picture): string {
  return `/api/library/exercises/${exercise.id}/pictures/${picture.name}`;
}

/** The text in the language, else in the first language it has. */
export function inLang(texts: Texts | null | undefined, lang: string): string {
  if (!texts) return '';
  return texts[lang as ExerciseLang] || Object.values(texts).find(v => !!v) || '';
}

/** The language {@link inLang}'s text is in. */
export function langOf(texts: Texts | null | undefined, lang: string): string | null {
  if (!texts) return null;
  return texts[lang as ExerciseLang] ? lang : Object.keys(texts).find(l => !!texts[l as ExerciseLang]) ?? null;
}

/** The picture of a shared exercise, in the marketplace. */
export function sharedPictureUrl(exercise: Pick<Exercise, 'id'>, picture: Picture): string {
  return `/api/marketplace/${exercise.id}/pictures/${picture.name}`;
}
