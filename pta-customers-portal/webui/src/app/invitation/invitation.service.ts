import { HttpClient } from '@angular/common/http';
import { inject, Injectable, signal } from '@angular/core';
import { firstValueFrom } from 'rxjs';

import { Texts } from '../i18n/translated';

/** What an invitation's link offers, as served by `/api/invitations/lookup`. */
export interface Offer {
  state: 'SENT' | 'USED' | 'CANCELLED' | 'EXPIRED' | 'UNKNOWN';
  inviter?: string | null;
  /** the e-mail's */
  language?: string;
  /** the free session is one of these */
  sessions: { id: string; name: string; names?: Texts | null }[];
}

/** What became of it when registering: FAILED may be asked again. */
export type Outcome = 'GIVEN' | 'REFUSED' | 'FAILED';

/** What this browser keeps of an invitation until its free session is given: the link, then the session chosen. */
interface Kept {
  token?: string;
  session?: string;
  outcome?: Outcome;
}

const KEY = 'pta-invitation';

/**
 * The invitation the visitor came with, kept in the browser while they create their account and check their e-mail.
 */
@Injectable({ providedIn: 'root' })
export class InvitationService {
  private readonly http = inject(HttpClient);
  private readonly kept = signal<Kept>(read());

  readonly token = () => (this.kept().outcome ? undefined : this.kept().token);
  readonly outcome = () => this.kept().outcome;

  lookUp(token: string): Promise<Offer> {
    return firstValueFrom(this.http.post<Offer>('/api/invitations/lookup', { token }));
  }

  keep(token: string): void {
    this.write({ token });
  }

  forget(): void {
    this.write({});
  }

  /** The registration's answer; only what failed keeps the link, to ask again. */
  settled(token: string, session: string, outcome: Outcome): void {
    this.write(outcome === 'FAILED' ? { token, session, outcome } : { outcome });
  }

  /** Asks again for the free session that could not be given when registering. */
  async again(): Promise<void> {
    const { token, session } = this.kept();
    if (!token || !session) return this.forget();
    const { invitation } = await firstValueFrom(this.http.post<{ invitation: Outcome }>('/api/me/invitation', { token, session }));
    this.settled(token, session, invitation);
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

function read(): Kept {
  try {
    return JSON.parse(localStorage.getItem(KEY) ?? '{}') ?? {};
  } catch {
    return {};
  }
}
