import { Component, inject, resource, signal } from '@angular/core';
import { Router, RouterLink } from '@angular/router';

import { chf, day } from '../api';
import { Article, ArticlesService, KINDS } from './articles.service';

/** The shop's articles by name: sessions, subscriptions and passes, on sale or closed. */
@Component({
  selector: 'pta-articles-page',
  imports: [RouterLink],
  templateUrl: './articles-page.html',
})
export class ArticlesPage {
  private readonly service = inject(ArticlesService);
  private readonly router = inject(Router);

  protected readonly kinds = KINDS;
  protected readonly kind = signal<string | null>(null);
  protected readonly articles = resource({ params: () => ({ kind: this.kind() }), loader: ({ params }) => this.service.list(params.kind) });

  protected chf = chf;
  protected day = day;

  protected open(article: Article) {
    this.router.navigate(['/articles', article.id]);
  }
}
