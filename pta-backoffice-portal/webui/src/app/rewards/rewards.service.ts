import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { firstValueFrom } from 'rxjs';

/** What a client got for a new client they brought. */
export interface Reward {
  id: string;
  source: 'INVITATION' | 'GIFT';
  /** one session to choose, months of a subscription, or sessions of a pass */
  kind: 'SESSION' | 'MONTHS' | 'SESSIONS';
  amount: number;
  /** the session chosen, or the subscription or pass offered */
  article?: string | null;
  earnedAt: string;
  state: 'TO_CHOOSE' | 'GIVEN' | 'EXPIRED';
  chooseBefore?: string | null;
  from?: string | null;
  to?: string | null;
  /** none when they are no longer a client */
  client?: { id: string; name?: string; former?: boolean } | null;
  friend?: { id: string; name?: string; former?: boolean } | null;
}

export interface RewardSettings {
  /** a free session for each friend invited who booked theirs */
  forInvitations: boolean;
  /** by article: the months for a subscription, the sessions for a pass; nothing for one that is not there */
  forGifts: Record<string, number>;
}

@Injectable({ providedIn: 'root' })
export class RewardsService {
  private readonly http = inject(HttpClient);

  list(): Promise<Reward[]> {
    return firstValueFrom(this.http.get<Reward[]>('/api/rewards'));
  }

  settings(): Promise<RewardSettings> {
    return firstValueFrom(this.http.get<RewardSettings>('/api/reward-settings'));
  }

  save(settings: RewardSettings): Promise<RewardSettings> {
    return firstValueFrom(this.http.put<RewardSettings>('/api/reward-settings', settings));
  }
}
