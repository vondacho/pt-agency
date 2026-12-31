import { HttpClient } from '@angular/common/http';
import { inject, Injectable, InjectionToken } from '@angular/core';
import { firstValueFrom } from 'rxjs';

import type { Article } from '../articles/articles.service';

/** Leaves for the payment page; replaced in tests. */
export const NAVIGATE_AWAY = new InjectionToken<(url: string) => void>('navigate away', {
  providedIn: 'root',
  factory: () => (url: string) => window.location.assign(url),
});

/** Whether the article can be offered: a subscription or a pass on sale to clients, no trial. */
export function giftable(a: Article): boolean {
  return a.onSale === true && a.clients !== false && a.profile.some((p) => p === 'SUBSCRIPTION' || p === 'PASS')
    && !a.profile.includes('TRIAL') && !a.profile.includes('PROGRAM');
}

/** A pass or a subscription offered by e-mail. */
export interface Gift {
  id: string;
  /** none once its link no longer works: it is then forgotten */
  address?: string | null;
  /** null: a client who left long ago */
  giver?: string | null;
  giverKind: 'OWNER' | 'STAFF' | 'COACH' | 'CUSTOMER';
  /** the article's name when it was offered */
  article: string;
  createdAt: string;
  expiresAt?: string | null;
  /** SENDING: paid, its e-mail on the way */
  state: 'UNPAID' | 'SENDING' | 'SENT' | 'USED' | 'CANCELLED' | 'REFUNDED' | 'EXPIRED';
  /** how many times it can be sent again */
  resends: number;
  /** what was paid for it, in the currency's minor unit; none: free, or not paid */
  amount?: number | null;
  currency?: string | null;
  /** paid, and its payment can still be given back; told to the owner */
  refundable?: boolean;
  /** whose it is, once used; told to the owner */
  customer?: { id: string; name?: string | null; former?: boolean } | null;
}

export interface NewGift {
  address: string;
  language: string;
  message: string;
  article: string;
}

/** Why someone cannot offer; NO_PAYMENT: only the owner can, for free; PAYMENT_UNAVAILABLE: whether they could pay is not known now. */
export type Obstacle = 'DEMO' | 'NO_SITE' | 'NO_PAYMENT' | 'PAYMENT_UNAVAILABLE';
export type PaymentStatus = 'PENDING' | 'PAID' | 'ACTIVATED' | 'EXPIRED' | 'FAILED' | 'REFUNDED';

@Injectable({ providedIn: 'root' })
export class GiftsService {
  private readonly http = inject(HttpClient);

  /** Why nobody can offer; none when gifts are possible. */
  async obstacle(): Promise<Obstacle | null> {
    return (await firstValueFrom(this.http.get<{ obstacle?: Obstacle | null }>('/api/gifts/availability'))).obstacle ?? null;
  }

  list(): Promise<Gift[]> {
    return firstValueFrom(this.http.get<Gift[]>('/api/gifts'));
  }

  /** The owner's leaves at once. The staff's: where to pay it, or nothing when that page could not be opened. */
  offer(gift: NewGift): Promise<{ id: string; address?: string; checkoutUrl?: string }> {
    return firstValueFrom(this.http.post<{ id: string; address?: string; checkoutUrl?: string }>('/api/gifts', gift));
  }

  /** Where to pay one that was not. */
  async pay(id: string, language: string): Promise<string> {
    return (await firstValueFrom(this.http.post<{ checkoutUrl: string }>(`/api/gifts/${id}/payment`, { language }))).checkoutUrl;
  }

  async payment(order: string): Promise<PaymentStatus> {
    return (await firstValueFrom(this.http.get<{ status: PaymentStatus }>(`/api/gifts/payments/${order}`))).status;
  }

  /** Cancels a paid one that nobody used, and gives its payment back. */
  refund(id: string): Promise<{ amount: number; currency: string }> {
    return firstValueFrom(this.http.post<{ amount: number; currency: string }>(`/api/gifts/${id}/refund`, null));
  }

  /** Another link, to {@code address}: the former no longer works. */
  sendAgain(id: string, address: string): Promise<{ address?: string }> {
    return firstValueFrom(this.http.post<{ address?: string }>(`/api/gifts/${id}/resend`, { address }));
  }

  cancel(id: string): Promise<void> {
    return firstValueFrom(this.http.delete<void>(`/api/gifts/${id}`));
  }
}
