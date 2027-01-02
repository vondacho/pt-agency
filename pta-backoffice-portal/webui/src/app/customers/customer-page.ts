import { Component, computed, inject, input, resource, signal } from '@angular/core';
import { RouterLink } from '@angular/router';

import { day, moment, problemDetail } from '../api';
import { Article, ArticlesService } from '../articles/articles.service';
import { AuthService } from '../auth/auth.service';
import { t, tp } from '../i18n/i18n';
import { SortHeader, Sorting } from '@pta/webui-kit/sort';
import { Address, Closure, CustomerDetail, CustomersService, RequestRow, SubscriptionRow } from './customers.service';

/**
 * A customer: contact details, subscriptions (current and past) and subscription requests. The owner may give them a free
 * pass: one session of the article chosen, within a month.
 */
@Component({
  selector: 'pta-customer-page',
  imports: [RouterLink, SortHeader],
  templateUrl: './customer-page.html',
})
export class CustomerPage {
  private readonly service = inject(CustomersService);
  private readonly articles = inject(ArticlesService);
  protected readonly auth = inject(AuthService);

  readonly id = input.required<string>();
  protected readonly customer = resource({ params: () => ({ id: this.id() }), loader: ({ params }) => this.service.get(params.id) });
  protected readonly subscriptionSorting = new Sorting<SubscriptionRow>('customer-subscriptions', {
    article: (s) => s.articleName, valid: (s) => s.from, used: (s) => this.used(s) ?? 0, status: (s) => !s.active,
  });
  protected readonly subscriptions = computed(() => this.subscriptionSorting.sort(this.customer.hasValue() ? this.customer.value().subscriptions : []));
  protected readonly requestSorting = new Sorting<RequestRow>('customer-requests', {
    requested: (r) => r.requestedAt, article: (r) => r.articleName, status: (r) => r.status,
  });
  protected readonly requests = computed(() => this.requestSorting.sort(this.customer.hasValue() ? this.customer.value().requests : []));

  protected day = day;
  protected moment = moment;
  protected readonly t = t;
  protected readonly tp = tp;

  /** The sessions on sale, one of which to give; null: not giving any. */
  protected readonly choices = signal<Article[] | null>(null);
  protected readonly chosen = signal('');
  protected readonly busy = signal(false);
  protected readonly error = signal('');
  protected readonly done = signal('');

  /** The sessions used, when their number is limited: the pass counts those left. */
  protected used(s: SubscriptionRow): number | null {
    return s.quotaMax == null ? null : s.quotaMax - (s.credits ?? 0);
  }

  protected openOffer() {
    return this.run(async () => {
      this.chosen.set('');
      this.choices.set((await this.articles.list('SESSION')).filter((a) => a.onSale));
    });
  }

  protected offer() {
    const article = this.choices()?.find((a) => a.id === this.chosen());
    if (!article) return;
    return this.run(async () => {
      const { to } = await this.service.offerSession(this.id(), article.id!);
      this.choices.set(null);
      this.done.set(t('customer.offered', { session: article.name, date: day(to) }));
      this.customer.reload();
    });
  }

  /** What closing the account changes, said before it is done; null: not closing it. */
  protected readonly closing = signal<Closure | null>(null);

  protected askToClose() {
    return this.run(async () => this.closing.set(await this.service.closure(this.id())));
  }

  protected close() {
    return this.run(async () => {
      await this.service.close(this.id());
      this.closing.set(null);
      this.done.set(t('customer.accountClosed'));
      this.customer.reload();
    });
  }

  protected reopen() {
    return this.run(async () => {
      await this.service.reopen(this.id());
      this.done.set(t('customer.accountReopened'));
      this.customer.reload();
    });
  }

  /** They lost their phone. */
  protected resetSecondFactor(client: CustomerDetail) {
    const name = [client.firstName, client.lastName].filter(Boolean).join(' ');
    if (!confirm(t('secondFactor.confirm', { name }))) return;
    return this.run(async () => {
      const { told } = await this.service.resetSecondFactor(this.id());
      this.done.set(t(told ? 'secondFactor.done' : 'secondFactor.notTold', { name }));
    });
  }

  /** What erasing who they were changes, said before it is done; null: not erasing it. */
  protected readonly erasing = signal<{ toCollect?: string[] } | null>(null);

  protected askToErase() {
    return this.run(async () => this.erasing.set(await this.service.toCollect(this.id())));
  }

  protected erase() {
    return this.run(async () => {
      await this.service.erase(this.id());
      this.erasing.set(null);
      this.done.set(t('customer.erased'));
      this.customer.reload();
    });
  }

  private async run(action: () => Promise<void>) {
    this.busy.set(true);
    this.error.set('');
    this.done.set('');
    try {
      await action();
    } catch (e) {
      this.error.set(problemDetail(e));
    } finally {
      this.busy.set(false);
    }
  }

  protected address(a?: Address): string {
    if (!a) return '';
    return [a.streetNo, [a.zip, a.city].filter(Boolean).join(' '), a.region, a.country].filter(Boolean).join(', ');
  }
}
