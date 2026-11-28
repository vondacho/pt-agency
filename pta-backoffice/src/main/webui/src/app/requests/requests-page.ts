import { Component, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';

import { moment, problemDetail, today } from '../api';
import { DeskRequest, RequestsService } from './requests.service';

/**
 * The requests waiting at the desk, oldest first. Once paid, the staff confirms one (the subscription starts on the
 * chosen day) or turns it down.
 */
@Component({
  selector: 'pta-requests-page',
  imports: [RouterLink],
  templateUrl: './requests-page.html',
})
export class RequestsPage {
  protected readonly requests = inject(RequestsService);

  protected readonly starts = signal<Record<string, string>>({});
  protected readonly busy = signal<string | null>(null);
  protected readonly error = signal('');
  protected readonly done = signal('');

  protected moment = moment;

  protected startOf(request: DeskRequest): string {
    return this.starts()[request.id] ?? today();
  }

  protected setStart(request: DeskRequest, value: string) {
    this.starts.update(starts => ({ ...starts, [request.id]: value }));
  }

  protected async confirm(request: DeskRequest) {
    await this.run(request, () => this.requests.confirm(request, this.startOf(request)),
      `${request.articleName ?? 'The subscription'} of ${request.customerName} is confirmed.`);
  }

  protected async turnDown(request: DeskRequest) {
    if (!confirm(`Turn down the request of ${request.customerName} for ${request.articleName ?? 'this article'}?`)) return;
    await this.run(request, () => this.requests.turnDown(request), `The request of ${request.customerName} is turned down.`);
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
