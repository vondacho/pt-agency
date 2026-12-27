import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { firstValueFrom } from 'rxjs';

/** A pass or a subscription offered by e-mail. */
export interface Gift {
  id: string;
  /** none once its link no longer works: it is then forgotten */
  address?: string | null;
  giver?: string | null;
  giverKind: 'OWNER' | 'STAFF' | 'COACH' | 'CUSTOMER';
  /** the article's name when it was offered */
  article: string;
  createdAt: string;
  expiresAt?: string | null;
  state: 'UNPAID' | 'SENT' | 'USED' | 'CANCELLED' | 'EXPIRED';
  /** how many times it can be sent again */
  resends: number;
  /** whose it is, once used */
  customer?: { id: string; name: string } | null;
}

export interface NewGift {
  address: string;
  language: string;
  message: string;
  article: string;
}

@Injectable({ providedIn: 'root' })
export class GiftsService {
  private readonly http = inject(HttpClient);

  /** Why nobody can offer; none when gifts are possible. */
  async obstacle(): Promise<'DEMO' | 'NO_SITE' | null> {
    return (await firstValueFrom(this.http.get<{ obstacle?: 'DEMO' | 'NO_SITE' | null }>('/api/gifts/availability'))).obstacle ?? null;
  }

  list(): Promise<Gift[]> {
    return firstValueFrom(this.http.get<Gift[]>('/api/gifts'));
  }

  offer(gift: NewGift): Promise<Gift> {
    return firstValueFrom(this.http.post<Gift>('/api/gifts', gift));
  }

  /** Another link, to {@code address}: the former no longer works. */
  sendAgain(id: string, address: string): Promise<Gift> {
    return firstValueFrom(this.http.post<Gift>(`/api/gifts/${id}/resend`, { address }));
  }

  cancel(id: string): Promise<void> {
    return firstValueFrom(this.http.delete<void>(`/api/gifts/${id}`));
  }
}
