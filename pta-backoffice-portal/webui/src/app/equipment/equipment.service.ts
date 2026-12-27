import { HttpClient, httpResource } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { firstValueFrom } from 'rxjs';

import type { Key } from '../i18n/i18n';

export const HEALTHS = ['GOOD', 'WORN', 'TO_REPAIR'] as const;
export type Health = (typeof HEALTHS)[number];
export const REASONS = ['BROKEN', 'LOST', 'SOLD', 'GIVEN'] as const;
export type Reason = (typeof REASONS)[number];
export const KINDS = ['ADDED', 'COUNTED', 'HEALTH', 'MOVED', 'REMOVED', 'USED'] as const;
export type Kind = (typeof KINDS)[number];

/** As the pages say them. */
export const STATES: Record<Health, Key> = { GOOD: 'equipment.is.GOOD', WORN: 'equipment.is.WORN', TO_REPAIR: 'equipment.is.TO_REPAIR' };
export const WHY: Record<Reason, Key> = {
  BROKEN: 'equipment.why.BROKEN', LOST: 'equipment.why.LOST', SOLD: 'equipment.why.SOLD', GIVEN: 'equipment.why.GIVEN',
};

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
  /** the session it was used in, and its title */
  session?: string | null;
  title?: string | null;
  /** counted: how many were known */
  before?: number | null;
}

/** So many for each session of a class, or for each of its participants. */
export interface Need {
  equipment: string;
  quantity: number;
  per: 'PARTICIPANT' | 'SESSION';
}

/** What a class (article) needs. */
export interface Needs {
  article: string;
  needs: Need[];
}

/** So many pieces short for a session, if it is full. */
export interface Shortage {
  session: string;
  title: string;
  day: string;
  start: string;
  equipment: string;
  name: string;
  missing: number;
}

export interface Uses {
  id?: string | null;
  name?: string | null;
  sessions: number;
  pieces: number;
}

/** How often it was used between two days, and where. */
export interface Usage {
  sessions: number;
  pieces: number;
  /** noted by the staff, out of the sessions */
  byHand: number;
  venues: Uses[];
  classes: Uses[];
}

/** What a coach found damaged or missing in a session. */
export interface Report {
  id: string;
  equipment: string;
  title: string;
  day: string;
  venue?: string | null;
  venueName?: string | null;
  problem: 'DAMAGED' | 'MISSING';
  quantity: number;
  note?: string | null;
  by?: string | null;
}

/** How many of the pieces are in this health; all of them without one. */
export function countOf(stock: Stock[], health?: Health): number {
  return stock.filter(s => !health || s.health === health).reduce((n, s) => n + s.quantity, 0);
}

@Injectable({ providedIn: 'root' })
export class EquipmentService {
  private readonly http = inject(HttpClient);

  /** What coaches found damaged or missing, not settled yet. */
  openReports() {
    return httpResource<Report[]>(() => '/api/equipment-reports', { defaultValue: [] });
  }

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

  usage(id: string, from: string, to: string): Promise<Usage> {
    return firstValueFrom(this.http.get<Usage>(`/api/equipment/${id}/usage`, { params: { from, to } }));
  }

  /** What the sessions between the days (default: the coming two weeks) will lack if they are full. */
  shortages(from?: string, to?: string): Promise<Shortage[]> {
    return firstValueFrom(this.http.get<Shortage[]>('/api/equipment-shortages', { params: from && to ? { from, to } : {} }));
  }

  needs(): Promise<Needs[]> {
    return firstValueFrom(this.http.get<Needs[]>('/api/equipment-needs'));
  }

  need(article: string, needs: Need[]): Promise<Needs> {
    return firstValueFrom(this.http.put<Needs>(`/api/equipment-needs/${article}`, { needs }));
  }

  /** Without a change, nothing was wrong. */
  settle(id: string, change: Change | null): Promise<unknown> {
    return firstValueFrom(this.http.post(`/api/equipment-reports/${id}/settlement`, { change }));
  }

  change(id: string, change: Change): Promise<Equipment> {
    return firstValueFrom(this.http.post<Equipment>(`/api/equipment/${id}/entries`, change));
  }
}
