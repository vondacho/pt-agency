import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { firstValueFrom } from 'rxjs';

export type Role = 'coach' | 'staff';

/** Someone who works for the business. */
export interface Member {
  id: string;
  name: string;
  address: string | null;
  coach: boolean;
  staff: boolean;
  owner: boolean;
  /** invited, has not accepted yet */
  waiting: boolean;
  /** a change stopped halfway */
  unfinished: boolean;
}

export interface Team {
  members: Member[];
  /** instructors who cannot sign in */
  withoutAccess: { id: string; name: string }[];
}

export interface NewMember {
  firstName: string;
  lastName: string;
  address: string;
  roles: Role[];
  /** who they are here already, an instructor without access */
  instructor?: string;
}

/** The business's coaches and staff: the owner's. */
@Injectable({ providedIn: 'root' })
export class TeamService {
  private readonly http = inject(HttpClient);

  read(): Promise<Team> {
    return firstValueFrom(this.http.get<Team>('/api/team'));
  }

  /** {@code told}: false when their e-mail did not leave. */
  add(someone: NewMember): Promise<{ name: string; told: boolean }> {
    return firstValueFrom(this.http.post<{ name: string; told: boolean }>('/api/team', someone));
  }

  change(id: string, roles: Role[]): Promise<{ sessions: number; told: boolean }> {
    return firstValueFrom(this.http.put<{ sessions: number; told: boolean }>(`/api/team/${id}`, { roles }));
  }

  /** How many sessions to come would have nobody to lead them. */
  async departure(id: string): Promise<number> {
    return (await firstValueFrom(this.http.get<{ sessions: number }>(`/api/team/${id}/departure`))).sessions;
  }

  async remove(id: string): Promise<void> {
    await firstValueFrom(this.http.delete(`/api/team/${id}`));
  }

  /** {@code told}: false when the e-mail did not leave. */
  resetSecondFactor(id: string): Promise<{ told: boolean }> {
    return firstValueFrom(this.http.delete<{ told: boolean }>(`/api/team/${id}/second-factor`));
  }

  async invite(id: string): Promise<void> {
    await firstValueFrom(this.http.post(`/api/team/${id}/invitation`, {}));
  }
}
