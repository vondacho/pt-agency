import { Component, computed, inject, resource, signal } from '@angular/core';
import { Router, RouterLink } from '@angular/router';

import { day, money } from '../api';
import { AuthService } from '../auth/auth.service';
import { t } from '../i18n/i18n';
import { SortHeader, Sorting } from '@pta/webui-kit/sort';
import { Article, ArticlesService, KINDS } from './articles.service';
import { labels, tagLabel } from './badges';

/** The shop's articles by name: sessions, subscriptions and passes, on sale or closed. */
@Component({
  selector: 'pta-articles-page',
  imports: [RouterLink, SortHeader],
  templateUrl: './articles-page.html',
})
export class ArticlesPage {
  private readonly service = inject(ArticlesService);
  private readonly router = inject(Router);

  protected readonly kinds = KINDS;
  protected readonly kind = signal<string | null>(null);
  protected readonly articles = resource({ params: () => ({ kind: this.kind() }), loader: ({ params }) => this.service.list(params.kind) });
  protected readonly sorting = new Sorting<Article>('articles', {
    name: (a) => a.name, kind: (a) => labels(a.profile).join(' '), price: (a) => a.price, onSale: (a) => a.validFrom, status: (a) => !a.onSale,
  }, { column: 'name' });
  protected readonly rows = computed(() => this.sorting.sort(this.articles.hasValue() ? this.articles.value() : []));

  private readonly currency = inject(AuthService).currency;
  protected readonly t = t;
  protected readonly labels = labels;
  protected readonly kindLabel = tagLabel;
  protected price(amount: number | null | undefined): string {
    return money(amount, this.currency());
  }
  protected day = day;

  protected open(article: Article) {
    this.router.navigate(['/articles', article.id]);
  }
}
