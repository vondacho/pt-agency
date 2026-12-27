import { HttpClient, HttpErrorResponse } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { firstValueFrom } from 'rxjs';

import { type Key, lang, t } from '../i18n/i18n';
import { problemDetail } from '../sessions/booking-actions.service';
import { NAVIGATE_AWAY } from '../shop/payment.service';

/** A pass or a subscription the participant offered to someone, as served by `/api/me/gifts`. */
export interface OfferedGift {
  id: string;
  /** none once its link no longer works: it is then forgotten */
  address?: string;
  /** the article's name when it was offered */
  article: string;
  createdAt: string;
  expiresAt?: string;
  /** SENDING: paid, its e-mail on the way */
  state: 'UNPAID' | 'SENDING' | 'SENT' | 'USED' | 'EXPIRED' | 'CANCELLED' | 'REFUNDED';
  /** how many times it can be sent again */
  resends: number;
}

export interface NewOffer {
  article: string;
  address: string;
  language: string;
  message: string;
}

/** The refusals said in the visitor's language. */
const REFUSED: Record<string, Key> = {
  InvalidAddress: 'invite.invalid', GiftMessageInvalid: 'offer.badMessage', GiftLimitReached: 'offer.limit',
  GiftsUnavailable: 'offer.closed', NotGiftable: 'offer.closed', NoPayment: 'offer.closed', NotForSale: 'offer.closed',
  GiftNotPayable: 'offer.notPayable', GiftNotOpen: 'offer.notPayable', GiftPaid: 'offer.paidAlready',
};

export function refusal(error: unknown): string {
  const said = error instanceof HttpErrorResponse ? REFUSED[(error.error as { code?: string } | null)?.code ?? ''] : undefined;
  return said ? t(said) : problemDetail(error);
}

/** What the participant offers and pays. */
@Injectable({ providedIn: 'root' })
export class OffersService {
  private readonly http = inject(HttpClient);
  private readonly navigateAway = inject(NAVIGATE_AWAY);

  /** Offers it, then leaves for the payment page; false when that page could not be opened: the gift waits in My space. */
  async offer(gift: NewOffer): Promise<boolean> {
    const { checkoutUrl } = await firstValueFrom(this.http.post<{ checkoutUrl?: string }>('/api/me/gifts', gift));
    if (checkoutUrl) this.navigateAway(checkoutUrl);
    return checkoutUrl !== undefined;
  }

  /** Leaves for the payment page of one not paid. */
  async pay(id: string): Promise<void> {
    this.navigateAway((await firstValueFrom(this.http.post<{ checkoutUrl: string }>(`/api/me/gifts/${id}/payment`, { language: lang() }))).checkoutUrl);
  }

  /** Another link, to {@code address}: the former no longer works. */
  sendAgain(id: string, address: string): Promise<unknown> {
    return firstValueFrom(this.http.post(`/api/me/gifts/${id}/resend`, { address }));
  }

  /** One not paid. */
  cancel(id: string): Promise<unknown> {
    return firstValueFrom(this.http.delete(`/api/me/gifts/${id}`));
  }
}
