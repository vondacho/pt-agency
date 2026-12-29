import { HttpClient } from '@angular/common/http';
import { inject, Injectable, InjectionToken } from '@angular/core';
import { firstValueFrom } from 'rxjs';

/** Leaves for the payment page; replaced in tests. */
export const NAVIGATE_AWAY = new InjectionToken<(url: string) => void>('navigate away', {
  providedIn: 'root',
  factory: () => (url: string) => window.location.assign(url),
});

/** A pass or a subscription the coach offered by e-mail. */
export interface Gift {
  id: string;
  /** none once its link no longer works: it is then forgotten */
  address?: string | null;
  /** the article's name when it was offered */
  article: string;
  createdAt: string;
  expiresAt?: string | null;
  /** SENDING: paid, its e-mail on the way */
  state: 'UNPAID' | 'SENDING' | 'SENT' | 'USED' | 'CANCELLED' | 'REFUNDED' | 'EXPIRED';
  /** how many times it can be sent again */
  resends: number;
  /** what was paid for it, in the currency's minor unit */
  amount?: number | null;
  currency?: string | null;
}

export interface MyGifts {
  /** why they cannot offer; none when they can */
  obstacle?: 'DEMO' | 'NO_SITE' | 'NO_PAYMENT' | 'PAYMENT_UNAVAILABLE' | null;
  /** what can be offered, for how much; null while the shop cannot be read */
  articles: { id: string; name: string; price: number }[] | null;
  currency: string;
  offered: Gift[];
}

export interface NewGift {
  address: string;
  language: string;
  message: string;
  article: string;
}

export type PaymentStatus = 'PENDING' | 'PAID' | 'ACTIVATED' | 'EXPIRED' | 'FAILED' | 'REFUNDED';

@Injectable({ providedIn: 'root' })
export class GiftsService {
  private readonly http = inject(HttpClient);

  mine(): Promise<MyGifts> {
    return firstValueFrom(this.http.get<MyGifts>('/api/gifts'));
  }

  /** Offers it: where to pay it, or nothing when that page could not be opened. */
  async offer(gift: NewGift): Promise<string | undefined> {
    return (await firstValueFrom(this.http.post<{ checkoutUrl?: string }>('/api/gifts', gift))).checkoutUrl;
  }

  /** Where to pay one that was not. */
  async pay(id: string, language: string): Promise<string> {
    return (await firstValueFrom(this.http.post<{ checkoutUrl: string }>(`/api/gifts/${id}/payment`, { language }))).checkoutUrl;
  }

  async payment(order: string): Promise<PaymentStatus> {
    return (await firstValueFrom(this.http.get<{ status: PaymentStatus }>(`/api/gifts/payments/${order}`))).status;
  }

  /** Another link, to {@code address}: the former no longer works. */
  sendAgain(id: string, address: string): Promise<{ address?: string }> {
    return firstValueFrom(this.http.post<{ address?: string }>(`/api/gifts/${id}/resend`, { address }));
  }

  /** One not paid. */
  cancel(id: string): Promise<void> {
    return firstValueFrom(this.http.delete<void>(`/api/gifts/${id}`));
  }
}
