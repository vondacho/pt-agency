import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { firstValueFrom } from 'rxjs';

/** How the business is paid: on its own Stripe account (CONNECTED), on the platform's own (OWN_ACCOUNT), or not yet. */
export interface PaymentStatus {
  mode: 'CONNECTED' | 'OWN_ACCOUNT' | 'NONE';
  account?: string | null;
  chargesEnabled: boolean;
  detailsSubmitted: boolean;
  payoutsEnabled: boolean;
  currency?: string | null;
  /** a demo business: never paid online */
  demo?: boolean;
}

/** A payment made online, as the owner reads it. */
export interface Payment {
  id: string;
  paidAt: string;
  /** a client who has a page: neither another business, nor someone of the team */
  customerId?: string | null;
  payer?: string | null;
  /** they left long ago: nobody knows any more who they were */
  former?: boolean;
  /** a gift paid by a coach or the staff */
  team: boolean;
  articleName: string;
  /** in the currency's minor unit */
  amount: number;
  currency: string;
  state: 'PAID' | 'REFUNDING' | 'REFUNDED';
  refundedAt?: string | null;
}

/** The server lists no more, the latest. */
export const MOST_PAYMENTS = 200;

@Injectable({ providedIn: 'root' })
export class PaymentsService {
  private readonly http = inject(HttpClient);

  status(): Promise<PaymentStatus> {
    return firstValueFrom(this.http.get<PaymentStatus>('/api/payments'));
  }

  /** What was paid online, the latest first; the owner's only. */
  received(): Promise<Payment[]> {
    return firstValueFrom(this.http.get<Payment[]>('/api/payments/received'));
  }

  /** Stripe's onboarding of the business's account (created if none): where to send the user. */
  async onboarding(country: string | null): Promise<string> {
    const link = await firstValueFrom(this.http.post<{ url: string }>('/api/payments/onboarding', { country }));
    return link.url;
  }
}
