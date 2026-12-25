import { Component, computed, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';

import { moment, problemDetail, today } from '../api';
import { t } from '../i18n/i18n';
import { SortHeader, Sorting } from '../sort';
import { DeskRequest, RequestsService } from './requests.service';

/**
 * The requests waiting at the desk, oldest first. Once paid, the staff confirms one (the subscription starts on the
 * chosen day) or turns it down.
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

  private async run(request: DeskRequest, action: () => Promise<void>, success: string) {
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
