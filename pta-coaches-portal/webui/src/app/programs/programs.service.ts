import { HttpClient, HttpParams } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { firstValueFrom } from 'rxjs';

import { Exercise } from '../library/library.service';

export type ProgramStatus = 'DRAFT' | 'ASSIGNED' | 'ARCHIVED';

/** An exercise and what to do: sets of reps, or of seconds. */
export interface Block {
  exercise: string;
  sets: number;
  reps?: number | null;
  seconds?: number | null;
  load?: string | null;
  tempo?: string | null;
  restSeconds?: number | null;
  notes?: string | null;
}

export interface Session {
  name: string;
  notes?: string | null;
  blocks: Block[];
}

/** A programme: a client's (customer), or a template (none). */
export interface ProgramInput {
  customer?: string | null;
  title: string;
  notes?: string | null;
  weeks: number;
  start?: string | null;
  status: ProgramStatus;
  sessions: Session[];
}

export interface Program extends ProgramInput {
  id: string;
  author: string;
  updatedAt: string;
  /** the client's name, in lists */
  customerName?: string | null;
  /** their account is closed: no name any more */
  former?: boolean;
}

/** A programme with the exercises it names, as the library has them now. */
export interface ProgramView {
  program: Program;
  exercises: Record<string, Exercise>;
}

@Injectable({ providedIn: 'root' })
export class ProgramsService {
  private readonly http = inject(HttpClient);

  list(query: { customer?: string; templates?: boolean } = {}): Promise<Program[]> {
    let params = new HttpParams();
    if (query.customer) params = params.set('customer', query.customer);
    if (query.templates) params = params.set('templates', 'true');
    return firstValueFrom(this.http.get<Program[]>('/api/programs', { params }));
  }

  get(id: string): Promise<ProgramView> {
    return firstValueFrom(this.http.get<ProgramView>(`/api/programs/${id}`));
  }

  create(program: ProgramInput): Promise<Program> {
    return firstValueFrom(this.http.post<Program>('/api/programs', program));
  }

  save(id: string, program: ProgramInput): Promise<Program> {
    return firstValueFrom(this.http.put<Program>(`/api/programs/${id}`, program));
  }

  copy(id: string, customer?: string | null): Promise<Program> {
    return firstValueFrom(this.http.post<Program>(`/api/programs/${id}/copy`, customer ? { customer } : {}));
  }

  remove(id: string): Promise<void> {
    return firstValueFrom(this.http.delete<void>(`/api/programs/${id}`));
  }
}
