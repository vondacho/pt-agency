import { httpResource } from '@angular/common/http';
import { Injectable, Signal } from '@angular/core';

import { Session } from './session.model';
import { locale, t, tp } from '../i18n/i18n';
import { Texts } from '../i18n/translated';
import type { Position } from '@pta/webui-kit/map/venue-map';

/** Everything to know about a session before booking it, as served by `GET /api/sessions/{id}/overview`. */
export interface SessionOverview {
  session: Session;
  /** What the course is about; absent when the catalogue is unavailable. */
  course?: { objectives: string[]; level?: string; prerequisites?: string; whatToBring?: string;
    /** the texts translated, by language; the objectives, all of them */
    translations?: Partial<Record<string, { objectives?: string[]; level?: string; prerequisites?: string; whatToBring?: string }>> };
  instructor?: { id: string; name: string; bio?: string };
  venue?: { id: string; name: string; address?: string; accessNotes?: string; mapUrl?: string; position?: Position; country?: string };
  /** The session's own note, e.g. "Focus on core strength this week." */
  note?: string;
  /** A booked seat can be cancelled until this many hours before the start; absent: until the start. */
  cancellationHours?: number;
  /** ISO local date-time until when a booked seat can be cancelled. */
  cancellableUntil?: string;
  cancellationOpen: boolean;
  /** Subscriptions and passes giving access: those on sale, and those the participant holds. */
  access: { id: string; name: string; names?: Texts; onSale: boolean; held: boolean; offered?: boolean; reserved?: boolean; trial?: boolean; price?: number | null }[];
  /** Whether the signed-in participant holds one valid on the session's day; absent when not signed in. */
  youHoldOne?: boolean;
  /** A part could not be fetched (catalogue or subscriptions). */
  incomplete: boolean;
}

@Injectable({ providedIn: 'root' })
export class SessionOverviewService {
  /** The overview of the session, reloaded whenever the id changes; idle without an id. */
  overviewOf(id: Signal<string | undefined>) {
    return httpResource<SessionOverview>(() => {
      const session = id();
      return session ? `/api/sessions/${encodeURIComponent(session)}/overview` : undefined;
    });
  }
}

/** "Free cancellation until Tue 24 Nov, 06:00" */
export function cancellationLabel(overview: SessionOverview): string {
  if (!overview.cancellableUntil) return t('overview.freeUntilStart');
  const until = new Date(overview.cancellableUntil);
  const date = until.toLocaleDateString(locale(), { weekday: 'short', day: 'numeric', month: 'short' });
  const time = until.toLocaleTimeString(locale(), { hour: '2-digit', minute: '2-digit' });
  const params = { date, time, hours: overview.cancellationHours ?? '' };
  return t(overview.cancellationOpen ? 'overview.freeUntil' : 'overview.closedOn', params);
}

/** How seats, the minimum, pre-booking and the waiting list work for this session. */
export function seatsRules(session: Session): string[] {
  const rules: string[] = [];
  if (session.maxSeats != null) {
    rules.push(tp('overview.seatsTaken', session.maxSeats, { booked: session.bookedSeats }));
  } else {
    rules.push(t('overview.noLimit', { booked: session.bookedSeats }));
  }
  if (session.minSeats != null && session.minSeats > 1) {
    rules.push(session.confirmed
      ? t('overview.takesPlace', { min: session.minSeats })
      : t('overview.needsMin', { min: session.minSeats }));
  }
  if (session.maxSeats != null) {
    rules.push(t('overview.waitingRule'));
  }
  return rules;
}
