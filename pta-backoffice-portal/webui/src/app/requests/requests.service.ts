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

/** A product a customer or another business paid online, to be handed over at the studio. */
export interface ToHandOver {
  id: string;
  /** absent for another business */
  customerId?: string | null;
  customerName?: string | null;
  /** their account is closed: who they were is the owner's to know */
  former?: boolean;
  email?: string | null;
  articleName: string;
  /** in the currency's minor unit */
  amount: number;
  currency: string;
  paidAt: string;
}

@Injectable({ providedIn: 'root' })
export class RequestsService {
  private readonly http = inject(HttpClient);

  readonly pending = httpResource<DeskRequest[]>(() => '/api/subscription-requests', { defaultValue: [] });
  readonly products = httpResource<ToHandOver[]>(() => '/api/orders/to-collect', { defaultValue: [] });
  /** What waits at the desk: requests to confirm, products to hand over. */
  readonly count = computed(() => (this.pending.hasValue() ? this.pending.value().length : 0)
    + (this.products.hasValue() ? this.products.value().length : 0));

  /** Confirms the request once paid: the subscription starts on {@code from}. */
  async confirm(request: DeskRequest, from: string): Promise<void> {
    await firstValueFrom(this.http.post(`/api/subscription-requests/${request.customerId}/${request.id}/confirmation`, null,
      { params: { from } }));
    this.pending.reload();
  }

  /** The customer came and took their product. */
  async handOver(order: ToHandOver): Promise<void> {
    await firstValueFrom(this.http.post(`/api/orders/${order.id}/hand-over`, null));
    this.products.reload();
  }

  async turnDown(request: DeskRequest): Promise<void> {
    await firstValueFrom(this.http.delete(`/api/subscription-requests/${request.customerId}/${request.id}`));
    this.pending.reload();
  }
}
