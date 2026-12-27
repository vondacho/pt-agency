import { HttpClient, httpResource } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { firstValueFrom } from 'rxjs';

import type { Key } from '../i18n/i18n';

export const HEALTHS = ['GOOD', 'WORN', 'TO_REPAIR'] as const;
export type Health = (typeof HEALTHS)[number];
export const REASONS = ['BROKEN', 'LOST', 'SOLD', 'GIVEN'] as const;
export type Reason = (typeof REASONS)[number];
export const KINDS = ['ADDED', 'COUNTED', 'HEALTH', 'MOVED', 'REMOVED', 'USED'] as const;
export type Kind = (typeof KINDS)[number] | 'MAINTAINED';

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
  /** each piece has a number and a label of its own: then its pieces */
  labelled?: boolean;
  pieces?: Piece[];
  maintenanceMonths?: number | null;
  /** when it was last maintained, and when it is to be */
  maintained?: string | null;
  maintenanceDue?: string | null;
  /** the owner's only: how long one lasts, when they were bought, and how many of which that is not known */
  lifeYears?: number | null;
  purchases?: Purchase[];
  unknown?: number;
}

export interface Piece {
  number: number;
  venue?: string | null;
  health: Health;
}

/** Pieces bought together, `left` of them still there; `price`: what one cost. */
export interface Purchase {
  id: string;
  bought: string;
  price?: number | null;
  quantity: number;
  left: number;
}

/** What it cost and is worth, `unpriced` left aside. */
export interface Worth {
  equipment: string;
  paid: number;
  value: number;
  unpriced: number;
}

/** What is said of a kind; left out: as it is, 0: none. */
export interface Description {
  name: string;
  note: string;
  archived: boolean;
  labelled?: boolean;
  maintenanceMonths?: number;
  lifeYears?: number;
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
  /** the numbers of those concerned, when each has one */
  pieces?: number[] | null;
  /** added: when they were bought, and what one cost (the owner's) */
  bought?: string | null;
  price?: number | null;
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
  /** maintained: what it cost (the owner's) */
  cost?: number | null;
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

/** An amount typed: null when empty, undefined when it is not one. */
export function amount(typed: string): number | null | undefined {
  const text = typed.trim().replace(',', '.');
  if (!text) return null;
  return /^\d{1,7}(\.\d{1,2})?$/.test(text) ? Number(text) : undefined;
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

  /** With its history, or that of one of its pieces. */
  one(id: string, piece?: number): Promise<Equipment & { entries: Entry[] }> {
    return firstValueFrom(this.http.get<Equipment & { entries: Entry[] }>(`/api/equipment/${id}`, { params: piece ? { piece } : {} }));
  }

  add(name: string, note: string): Promise<Equipment> {
    return firstValueFrom(this.http.post<Equipment>('/api/equipment', { name, note }));
  }

  describe(id: string, as: Description): Promise<Equipment> {
    return firstValueFrom(this.http.put<Equipment>(`/api/equipment/${id}`, as));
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

  /** Reports to settle, and kinds to maintain soon. */
  attention() {
    return httpResource<{ reports: number; maintenance: number }>(() => '/api/equipment-attention');
  }

  /** The owner's: kind by kind, on the day. */
  value(on: string): Promise<Worth[]> {
    return firstValueFrom(this.http.get<Worth[]>('/api/equipment-value', { params: { on } }));
  }

  maintained(id: string, done: { day: string; note: string | null; cost?: number }): Promise<unknown> {
    return firstValueFrom(this.http.post(`/api/equipment/${id}/maintenance`, done));
  }

  /** Those bought together, or `quantity` of which that is not known. */
  bought(id: string, purchase: string | null, as: { bought: string; price: number | null; quantity?: number }): Promise<unknown> {
    const path = `/api/equipment/${id}/purchases`;
    return firstValueFrom(purchase ? this.http.put(`${path}/${purchase}`, as) : this.http.post(path, as));
  }

  change(id: string, change: Change): Promise<Equipment> {
    return firstValueFrom(this.http.post<Equipment>(`/api/equipment/${id}/entries`, change));
  }
}
