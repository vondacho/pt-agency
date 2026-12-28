import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { firstValueFrom } from 'rxjs';

import { Texts } from '../i18n/translated';
import { ProgramExercise, Texts as Words } from '../training/programs.service';

/** A file to open, or a link (`url`) to a video hosted elsewhere. */
export interface LibraryContent {
  id: string;
  title: string;
  url?: string;
  contentType?: string;
  size?: number;
}

export interface LibraryProduct {
  id: string;
  name: string;
  names?: Texts;
  boughtAt: string;
  contents: LibraryContent[];
}

export interface LibraryPack {
  id: string;
  title: Words;
  description?: Words | null;
  boughtAt: string;
  exercises: ProgramExercise[];
}

/** What the participant bought to open online. */
export interface Library {
  products: LibraryProduct[];
  packs: LibraryPack[];
  /** what could not be read this time */
  missing?: ('products' | 'packs')[];
}

@Injectable({ providedIn: 'root' })
export class LibraryService {
  private readonly http = inject(HttpClient);

  mine(): Promise<Library> {
    return firstValueFrom(this.http.get<Library>('/api/me/library'));
  }
}

export function fileUrl(product: LibraryProduct, content: LibraryContent): string {
  return content.url ?? `/api/me/library/products/${product.id}/files/${content.id}`;
}

export function packPictureUrl(exercise: string, picture: { name: string }): string {
  return `/api/me/library/exercises/${exercise}/pictures/${encodeURIComponent(picture.name)}`;
}
