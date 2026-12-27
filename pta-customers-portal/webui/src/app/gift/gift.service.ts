import { HttpClient } from '@angular/common/http';
import { inject, Injectable, signal } from '@angular/core';
import { firstValueFrom } from 'rxjs';

import { locale, t, tp } from '../i18n/i18n';
import { Texts } from '../i18n/translated';
import type { Outcome } from '../invitation/invitation.service';

/** A pass or a subscription: how long it lasts (e.g. P3M), and the sessions included, none when unlimited. */
export interface Item {
  name: string;
  names?: Texts | null;
  duration: string;
  sessions?: number | null;
}

/** What a gift's link gives, as served by `/api/gifts/lookup`; UNKNOWN has nothing more. */
export interface GiftOffer {
  state: 'SENT' | 'USED' | 'CANCELLED' | 'EXPIRED' | 'UNKNOWN';
  giver?: string | null;
  /** the e-mail's */
  language?: string;
  message?: string | null;
  expiresAt?: string | null;
  item?: Item;
}

/** What this browser keeps of a gift until it is given: its link, and what became of it. */
interface Kept {
  token?: string;
  outcome?: Outcome;
}

const KEY = 'pta-gift';

/** The gift the visitor came with, kept in the browser while they sign in or create their account. */
@Injectable({ providedIn: 'root' })
export class GiftService {
  private readonly http = inject(HttpClient);
  private readonly kept = signal<Kept>(read());

  readonly token = () => (this.kept().outcome ? undefined : this.kept().token);
  readonly outcome = () => this.kept().outcome;

  lookUp(token: string): Promise<GiftOffer> {
    return firstValueFrom(this.http.post<GiftOffer>('/api/gifts/lookup', { token }));
  }

  keep(token: string): void {
    this.write({ token });
  }

  forget(): void {
    this.write({});
  }

  /** What became of it; only what failed keeps the link, to ask again. */
  settled(token: string, outcome: Outcome): void {
    this.write(outcome === 'FAILED' ? { token, outcome } : { outcome });
  }

  /** The participant takes it, or asks again for what could not be given. */
  async take(token = this.kept().token): Promise<Outcome | undefined> {
    if (!token) {
      this.forget();
      return undefined;
    }
    const { gift } = await firstValueFrom(this.http.post<{ gift: Outcome }>('/api/me/gift', { token }));
    this.settled(token, gift);
    return gift;
  }

  private write(kept: Kept): void {
    this.kept.set(kept);
    try {
      if (Object.keys(kept).length) localStorage.setItem(KEY, JSON.stringify(kept));
      else localStorage.removeItem(KEY);
    } catch {
      // storage unavailable (private mode): kept for this page only, the link opens again from the e-mail
    }
  }
}

/** E.g. 3 months · 10 sessions. */
export function terms(item: Item): string {
  const [, n, unit] = /^P(\d+)([YMD])/.exec(item.duration) ?? [];
  const days = Number(n);
  const [value, name] = unit === 'Y' ? [days, 'year'] : unit === 'M' ? [days, 'month'] : days % 7 === 0 ? [days / 7, 'week'] : [days, 'day'];
  const duration = n ? new Intl.NumberFormat(locale(), { style: 'unit', unit: name, unitDisplay: 'long' }).format(value) : '';
  return [duration, item.sessions == null ? t('shop.unlimited') : tp('shop.sessions', item.sessions)].filter(Boolean).join(' · ');
}

function read(): Kept {
  try {
    return JSON.parse(localStorage.getItem(KEY) ?? '{}') ?? {};
  } catch {
    return {};
  }
}
