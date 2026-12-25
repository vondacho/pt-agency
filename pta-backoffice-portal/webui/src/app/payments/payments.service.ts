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

@Injectable({ providedIn: 'root' })
export class PaymentsService {
  private readonly http = inject(HttpClient);

  status(): Promise<PaymentStatus> {
    return firstValueFrom(this.http.get<PaymentStatus>('/api/payments'));
  }

  /** Stripe's onboarding of the business's account (created if none): where to send the user. */
  async onboarding(country: string | null): Promise<string> {
    const link = await firstValueFrom(this.http.post<{ url: string }>('/api/payments/onboarding', { country }));
    return link.url;
  }
}
