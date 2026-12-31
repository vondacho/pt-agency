import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { firstValueFrom } from 'rxjs';

export interface Invitation {
  id: string;
  /** none once its link no longer works: it is then forgotten */
  address?: string | null;
  inviter?: string | null;
  inviterKind: 'OWNER' | 'STAFF' | 'COACH' | 'CUSTOMER';
  language: string;
  sentAt: string;
  expiresAt: string;
  state: 'SENT' | 'USED' | 'CANCELLED' | 'EXPIRED';
  /** who registered with it */
  customer?: { id: string; name?: string; former?: boolean } | null;
  /** the free session they chose */
  session?: string | null;
}

export interface InvitationSettings {
  /** the session articles an invited person chooses from */
  sessions: string[];
  clientsMayInvite: boolean;
  perClientPerYear: number;
  perCoachPerYear: number;
  perStaffPerYear: number;
  /** why nobody can invite; none when it is possible */
  obstacle?: 'DEMO' | 'NO_SESSION' | 'NO_SITE' | null;
}

@Injectable({ providedIn: 'root' })
export class InvitationsService {
  private readonly http = inject(HttpClient);

  list(): Promise<Invitation[]> {
    return firstValueFrom(this.http.get<Invitation[]>('/api/invitations'));
  }

  /** Sends an invitation, in place of an open one to the same address. */
  send(address: string, language: string): Promise<{ address: string; expiresAt: string }> {
    return firstValueFrom(this.http.post<{ address: string; expiresAt: string }>('/api/invitations', { address, language }));
  }

  /** How many more people who is signed in may invite this year; undefined: no limit. */
  async left(): Promise<number | undefined> {
    return (await firstValueFrom(this.http.get<{ left?: number }>('/api/invitations/left'))).left;
  }

  cancel(id: string): Promise<void> {
    return firstValueFrom(this.http.delete<void>(`/api/invitations/${id}`));
  }

  settings(): Promise<InvitationSettings> {
    return firstValueFrom(this.http.get<InvitationSettings>('/api/invitation-settings'));
  }

  save(settings: InvitationSettings): Promise<InvitationSettings> {
    const { obstacle: _, ...input } = settings;
    return firstValueFrom(this.http.put<InvitationSettings>('/api/invitation-settings', input));
  }
}
