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
  /** by language, e.g. `en` */
  translations?: Record<string, Translation>;
}

/** A programme template of the business, for a programme article to sell. */
export interface Template {
  id: string;
  title: string;
  weeks?: number | null;
}

/** The kinds the list filters on. */
export const KINDS = ['SESSION', 'SUBSCRIPTION', 'PASS', 'PROGRAM', 'PRODUCT'] as const;

@Injectable({ providedIn: 'root' })
export class ArticlesService {
  private readonly http = inject(HttpClient);

  /** The business's programme templates (asked when a programme is written). */
  templates(): Promise<Template[]> {
    return firstValueFrom(this.http.get<Template[]>('/api/articles/programs'));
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
