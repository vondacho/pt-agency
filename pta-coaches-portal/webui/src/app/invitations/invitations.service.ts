import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { firstValueFrom } from 'rxjs';

export interface Invitation {
  id: string;
  /** none once its link no longer works: it is then forgotten */
  address?: string | null;
  language: string;
  sentAt: string;
  expiresAt: string;
  state: 'SENT' | 'USED' | 'CANCELLED' | 'EXPIRED';
  /** who registered with it */
  customer?: string | null;
  /** who registered closed their account since: no name any more */
  former?: boolean;
}

export interface MyInvitations {
  /** why nobody can invite; none when it is possible */
  obstacle?: 'DEMO' | 'NO_SESSION' | 'NO_SITE' | null;
  /** how many more people they may invite this year; none when it is not known */
  left?: number;
  sent: Invitation[];
}

@Injectable({ providedIn: 'root' })
export class InvitationsService {
  private readonly http = inject(HttpClient);

  mine(): Promise<MyInvitations> {
    return firstValueFrom(this.http.get<MyInvitations>('/api/invitations'));
  }

  /** Sends an invitation, in place of an open one to the same address. */
  send(address: string, language: string): Promise<{ address: string }> {
    return firstValueFrom(this.http.post<{ address: string }>('/api/invitations', { address, language }));
  }

  cancel(id: string): Promise<void> {
    return firstValueFrom(this.http.delete<void>(`/api/invitations/${id}`));
  }
}
