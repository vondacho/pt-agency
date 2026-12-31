import { Component, computed, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';

import { moment, money, problemDetail, today } from '../api';
import { t } from '../i18n/i18n';
import { SortHeader, Sorting } from '@pta/webui-kit/sort';
import { DeskRequest, RequestsService, ToHandOver } from './requests.service';

/**
 * The requests waiting at the desk, oldest first. Once paid, the staff confirms one (the subscription starts on the
 * chosen day) or turns it down. Then the products paid online, until handed over.
 */
@Component({
  selector: 'pta-requests-page',
  imports: [RouterLink, SortHeader],
  templateUrl: './requests-page.html',
})
export class RequestsPage {
  protected readonly requests = inject(RequestsService);

  protected readonly starts = signal<Record<string, string>>({});
  protected readonly busy = signal<string | null>(null);
  protected readonly error = signal('');
  protected readonly done = signal('');

  protected moment = moment;
  protected readonly t = t;
  protected readonly sorting = new Sorting<DeskRequest>('requests', {
    requested: (r) => r.requestedAt, customer: (r) => r.customerName, article: (r) => r.articleName,
  }, { column: 'requested' });
  protected readonly rows = computed(() => this.sorting.sort(this.requests.pending.hasValue() ? this.requests.pending.value() : []));

  protected readonly productSorting = new Sorting<ToHandOver>('to-hand-over', {
    paid: (o) => o.paidAt, customer: (o) => o.customerName, product: (o) => o.articleName,
  }, { column: 'paid' });
  protected readonly products = computed(() =>
    this.productSorting.sort(this.requests.products.hasValue() ? this.requests.products.value() : []));

  protected price(order: ToHandOver): string {
    return money(order.amount / 100, order.currency);
  }

  protected async handOver(order: ToHandOver) {
    const words = { article: order.articleName, name: order.customerName ?? t('requests.customer') };
    if (!confirm(t('requests.confirmHandOver', words))) return;
    await this.run(order, () => this.requests.handOver(order), t('requests.handedOver', words));
  }

  protected startOf(request: DeskRequest): string {
    return this.starts()[request.id] ?? today();
  }

  protected setStart(request: DeskRequest, value: string) {
    this.starts.update(starts => ({ ...starts, [request.id]: value }));
  }

  protected async confirm(request: DeskRequest) {
    await this.run(request, () => this.requests.confirm(request, this.startOf(request)),
      t('requests.confirmed', { article: request.articleName ?? t('requests.theSubscription'), name: request.customerName }));
  }

  protected async turnDown(request: DeskRequest) {
    if (!confirm(t('requests.confirmTurnDown', { name: request.customerName, article: request.articleName ?? t('requests.thisArticle') }))) return;
    await this.run(request, () => this.requests.turnDown(request), t('requests.turnedDown', { name: request.customerName }));
  }

  private async run(request: { id: string }, action: () => Promise<void>, success: string) {
    this.busy.set(request.id);
    this.error.set('');
    this.done.set('');
    try {
      await action();
      this.done.set(success);
    } catch (e) {
      this.error.set(problemDetail(e));
    } finally {
      this.busy.set(null);
    }
  }
}
