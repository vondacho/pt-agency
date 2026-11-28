import { HttpClient, httpResource } from '@angular/common/http';
import { computed, inject, Injectable } from '@angular/core';
import { firstValueFrom } from 'rxjs';

/** A subscription request waiting at the desk: asked for in the shop, to be paid and confirmed at the desk. */
export interface DeskRequest {
  id: string;
  customerId: string;
  customerName: string;
  email?: string;
  articleId: string;
  articleName?: string;
  requestedAt: string;
}

@Injectable({ providedIn: 'root' })
export class RequestsService {
  private readonly http = inject(HttpClient);

  readonly pending = httpResource<DeskRequest[]>(() => '/api/subscription-requests', { defaultValue: [] });
  readonly count = computed(() => (this.pending.hasValue() ? this.pending.value().length : 0));

  /** Confirms the request once paid: the subscription starts on {@code from}. */
  async confirm(request: DeskRequest, from: string): Promise<void> {
    await firstValueFrom(this.http.post(`/api/subscription-requests/${request.customerId}/${request.id}/confirmation`, null,
      { params: { from } }));
    this.pending.reload();
  }

  async turnDown(request: DeskRequest): Promise<void> {
    await firstValueFrom(this.http.delete(`/api/subscription-requests/${request.customerId}/${request.id}`));
    this.pending.reload();
  }
}
