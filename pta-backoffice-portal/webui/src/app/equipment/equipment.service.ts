import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { firstValueFrom } from 'rxjs';

export const HEALTHS = ['GOOD', 'WORN', 'TO_REPAIR'] as const;
export type Health = (typeof HEALTHS)[number];
export const REASONS = ['BROKEN', 'LOST', 'SOLD', 'GIVEN'] as const;
export type Reason = (typeof REASONS)[number];
export const KINDS = ['ADDED', 'COUNTED', 'HEALTH', 'MOVED', 'REMOVED', 'USED'] as const;
export type Kind = (typeof KINDS)[number];

/** So many pieces at a venue, in this health; no venue: no fixed place. */
export interface Stock {
  venue?: string | null;
  health: Health;
  quantity: number;
}

/** A kind of equipment the business owns. */
export interface Equipment {
  id: string;
  name: string;
  note?: string | null;
  /** no longer used, kept for its history */
  archived: boolean;
  stock: Stock[];
}

/** What happened to some pieces; see pta-booking's `EquipmentChange`. */
export interface Change {
  kind: Kind;
  venue?: string | null;
  health?: Health | null;
  quantity: number;
  toVenue?: string | null;
  toHealth?: Health | null;
  reason?: Reason | null;
  /** when it was used */
  day?: string | null;
  note?: string | null;
}

/** A line of its history. */
export interface Entry extends Change {
  id: string;
  at: string;
  day: string;
  /** who did it; none: done by itself, when its venue was removed */
  by?: string | null;
  venueName?: string | null;
  toVenueName?: string | null;
  /** counted: how many were known */
  before?: number | null;
}

/** How many of the pieces are in this health; all of them without one. */
export function countOf(stock: Stock[], health?: Health): number {
  return stock.filter(s => !health || s.health === health).reduce((n, s) => n + s.quantity, 0);
}

@Injectable({ providedIn: 'root' })
export class EquipmentService {
  private readonly http = inject(HttpClient);

  list(): Promise<Equipment[]> {
    return firstValueFrom(this.http.get<Equipment[]>('/api/equipment'));
  }

  one(id: string): Promise<Equipment & { entries: Entry[] }> {
    return firstValueFrom(this.http.get<Equipment & { entries: Entry[] }>(`/api/equipment/${id}`));
  }

  add(name: string, note: string): Promise<Equipment> {
    return firstValueFrom(this.http.post<Equipment>('/api/equipment', { name, note }));
  }

  describe(id: string, name: string, note: string, archived: boolean): Promise<Equipment> {
    return firstValueFrom(this.http.put<Equipment>(`/api/equipment/${id}`, { name, note, archived }));
  }

  remove(id: string): Promise<unknown> {
    return firstValueFrom(this.http.delete(`/api/equipment/${id}`));
  }

  change(id: string, change: Change): Promise<Equipment> {
    return firstValueFrom(this.http.post<Equipment>(`/api/equipment/${id}/entries`, change));
  }
}
