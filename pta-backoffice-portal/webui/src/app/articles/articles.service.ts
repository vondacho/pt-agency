import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { firstValueFrom } from 'rxjs';

export interface Course {
  objectives: string[];
  level?: string | null;
  prerequisites?: string | null;
  whatToBring?: string | null;
  cancellationHours?: number | null;
}

/** An article's words in another language; blank or absent: not translated. */
export interface Translation {
  name?: string | null;
  description?: string | null;
  /** in place of all the article's own */
  objectives?: string[] | null;
  level?: string | null;
  prerequisites?: string | null;
  whatToBring?: string | null;
}

export interface Article {
  id?: string;
  name: string;
  description: string;
  validFrom: string;
  validTo?: string | null;
  price: number;
  profile: string[];
  grants: string[];
  quotaMin?: number | null;
  quotaMax?: number | null;
  course?: Course | null;
  onSale?: boolean;
  /** For a programme (PROGRAM): the template it sells, the customer's own copy once bought. */
  program?: string | null;
  /** For a product: none is left for now; shown in the shop, not sold. */
  soldOut?: boolean;
  /** For a pack of exercises (EXERCISES): the pack it sells. */
  pack?: string | null;
  /** For a digital product (DIGITAL): what it gives access to; changed on its own, never by saving the article. */
  contents?: Content[];
  /** For a product, digital or not, or a pack: whether customers can buy it; its price for other businesses. Read only here. */
  clients?: boolean;
  businessPrice?: number | null;
  /** by language, e.g. `en` */
  translations?: Record<string, Translation>;
}

/** A file of a digital product, or a link (`url`) to a video hosted elsewhere. */
export interface Content {
  id: string;
  title: string;
  url?: string | null;
  fileName?: string | null;
  contentType?: string | null;
  size?: number | null;
}

/** The largest file the shop keeps. */
export const MAX_FILE = 25 * 1024 * 1024;
/** At most this many files and links per product. */
export const MAX_CONTENTS = 20;

/** One of the business's packs of exercises, for an article to sell; its title by language. */
export interface PackChoice {
  id: string;
  title: Record<string, string>;
  exercises: number;
}

/** A programme template of the business, for a programme article to sell. */
export interface Template {
  id: string;
  title: string;
  weeks?: number | null;
}

/** The kinds the list filters on. */
export const KINDS = ['SESSION', 'SUBSCRIPTION', 'PASS', 'PROGRAM', 'EXERCISES', 'DIGITAL', 'PRODUCT'] as const;

@Injectable({ providedIn: 'root' })
export class ArticlesService {
  private readonly http = inject(HttpClient);

  /** The business's programme templates (asked when a programme is written). */
  templates(): Promise<Template[]> {
    return firstValueFrom(this.http.get<Template[]>('/api/articles/programs'));
  }

  /** The business's packs of exercises (asked when an article sells one). */
  packs(): Promise<PackChoice[]> {
    return firstValueFrom(this.http.get<PackChoice[]>('/api/articles/packs'));
  }

  addFile(article: string, file: File): Promise<Content> {
    return firstValueFrom(this.http.post<Content>(`/api/articles/${article}/contents/files`, file,
      { params: { name: file.name }, headers: { 'Content-Type': 'application/octet-stream' } }));
  }

  addLink(article: string, title: string, url: string): Promise<Content> {
    return firstValueFrom(this.http.post<Content>(`/api/articles/${article}/contents/links`, { title, url }));
  }

  removeContent(article: string, content: string): Promise<void> {
    return firstValueFrom(this.http.delete<void>(`/api/articles/${article}/contents/${content}`));
  }

  list(kind: string | null): Promise<Article[]> {
    return firstValueFrom(this.http.get<Article[]>('/api/articles', { params: kind ? { tag: kind } : {} }));
  }

  get(id: string): Promise<Article> {
    return firstValueFrom(this.http.get<Article>(`/api/articles/${id}`));
  }

  save(article: Article): Promise<Article> {
    return firstValueFrom(article.id
      ? this.http.put<Article>(`/api/articles/${article.id}`, article)
      : this.http.post<Article>('/api/articles', article));
  }

  /** Closes the article (no longer on sale); {@code force}: removes it. */
  remove(id: string, force: boolean): Promise<void> {
    return firstValueFrom(this.http.delete<void>(`/api/articles/${id}`, { params: { force } }));
  }
}
