import { HttpClient, httpResource } from '@angular/common/http';
import { computed, inject, Injectable } from '@angular/core';
import { firstValueFrom } from 'rxjs';

import { AuthService } from '../auth/auth.service';
import { Texts } from '../i18n/translated';

/** What a cancelled session gives back. */
export type Given = 'PASS' | 'PAYMENT' | 'NOT_CHARGED' | 'INCLUDED' | 'TOO_LATE';

/** What closing the account changes, or changed. */
export interface Closure {
  closed: boolean;
  by?: 'CLIENT' | 'OWNER';
  /** The day their name and contact details are erased. */
  keptUntil: string;
  /** Absent when the planning does not say for now. */
  sessions?: { title: string; titles?: Texts; start: string; stop: string; given: Given }[];
  subscriptions: { name: string; names?: Texts; to?: string; sessions?: number }[];
  invitations: number;
}

/** The client's account in this business: closed and opened again by themselves. */
@Injectable()
export class ClosureService {
  private readonly http = inject(HttpClient);
  private readonly auth = inject(AuthService);
  private readonly known = computed(() => this.auth.me().linked || !!this.auth.me().closed);
  readonly closure = httpResource<Closure>(() => (this.known() ? '/api/me/closure' : undefined));

  async close(): Promise<void> {
    await firstValueFrom(this.http.post<Closure>('/api/me/closure', {}));
    this.auth.reload();
  }

  async open(): Promise<void> {
    await firstValueFrom(this.http.delete<void>('/api/me/closure'));
    this.auth.reload();
  }
}
