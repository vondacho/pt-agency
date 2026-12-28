import { HttpClient, httpResource } from '@angular/common/http';
import { computed, inject, Injectable, InjectionToken, Signal } from '@angular/core';
import { firstValueFrom } from 'rxjs';

import { AuthService } from '../auth/auth.service';
import { lang, locale } from '../i18n/i18n';

/** A payment of the participant, as served by `/api/me/payments`. */
export interface MyPayment {
  id: string;
  articleId: string;
  name: string;
  /** In the currency's minor unit (centimes, cents). */
  amount: number;
  currency: string;
  /** ISO date the subscription starts. */
  startDate: string;
  /** PENDING: not paid yet · PAID: subscription on its way · ACTIVATED · EXPIRED · FAILED · REFUNDED */
  status: 'PENDING' | 'PAID' | 'ACTIVATED' | 'EXPIRED' | 'FAILED' | 'REFUNDED';
  /** A session paid when booked, rather than a subscription or a pass. */
  appointment?: boolean;
  /** A programme of exercises: theirs to follow in "My programme". */
  program?: boolean;
  /** A physical product, to collect at the studio until `handedOverAt`. */
  product?: boolean;
  handedOverAt?: string;
  /** A digital product, or a pack of exercises: theirs to open in "My purchases". */
  digital?: boolean;
  pack?: boolean;
  /** A pass or a subscription offered to someone: its link leaves once paid. */
  gift?: boolean;
  /** Paid twice, or cannot be given: about to be refunded. */
  refunding?: boolean;
  createdAt: string;
  paidAt?: string;
}

/** A product paid, still waiting for the participant at the studio. */
export function toCollect(payment: MyPayment): boolean {
  return payment.product === true && payment.status === 'ACTIVATED' && !payment.handedOverAt;
}

/** Paid, and theirs to open for good: never bought twice. */
export function opensOnline(payment: MyPayment): boolean {
  return (payment.digital === true || payment.pack === true) && payment.status === 'ACTIVATED';
}

/** Leaves the SPA for the payment page; replaced in tests. */
export const NAVIGATE_AWAY = new InjectionToken<(url: string) => void>('navigate away', {
  providedIn: 'root',
  factory: () => (url: string) => window.location.assign(url),
});

/** Subscriptions start at the latest this many days ahead (as pta-invoicing enforces). */
export const MAX_DAYS_AHEAD = 60;

/** The participant's settled payments, latest first (My space). */
@Injectable({ providedIn: 'root' })
export class MyPayments {
  private readonly me = inject(AuthService).me;
  private readonly linked = computed(() => this.me().authenticated && this.me().linked);
  readonly payments = httpResource<MyPayment[]>(() => (this.linked() ? '/api/me/payments' : undefined), { defaultValue: [] });
}

@Injectable({ providedIn: 'root' })
export class PaymentService {
  private readonly http = inject(HttpClient);
  private readonly navigateAway = inject(NAVIGATE_AWAY);

  /** Opens the payment and sends the participant to it (Stripe's page, in the participant's language). */
  async pay(articleId: string, startDate: string): Promise<void> {
    const started = await firstValueFrom(this.http.post<{ id: string; checkoutUrl: string }>('/api/me/payments',
      { articleId, startDate, language: lang() }));
    this.navigateAway(started.checkoutUrl);
  }

  paymentOf(id: Signal<string | undefined>) {
    return httpResource<MyPayment>(() => {
      const payment = id();
      return payment ? `/api/me/payments/${encodeURIComponent(payment)}` : undefined;
    });
  }
}

/** 13900 in minor units and `chf` → "CHF 139.00", in the current language; `eur` → "139,00 €" in Portuguese. */
export function amount(minor: number, currency = 'chf'): string {
  return new Intl.NumberFormat(locale(), { style: 'currency', currency: currency.toUpperCase() }).format(minor / 100);
}
