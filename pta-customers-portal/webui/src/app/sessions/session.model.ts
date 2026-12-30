import { t, tp } from '../i18n/i18n';
import { Texts } from '../i18n/translated';

/** A training session as served by `GET /api/sessions` (source of truth: pta-booking). */
export interface Session {
  id: string;
  title: string;
  /** The title in other languages, when it is its article's name and that is translated: see {@link titleOf}. */
  titles?: Texts;
  /** ISO local date, e.g. `2026-11-23` */
  day: string;
  /** ISO local time, e.g. `18:00:00` */
  start: string;
  stop: string;
  location: string;
  /** The business's venue it takes place at, by its id, if any. */
  venue?: string | null;
  /** Bookings required for the session to take place; absent when there is no minimum. */
  minSeats?: number;
  /** Seats offered; absent when unlimited. */
  maxSeats?: number;
  bookedSeats: number;
  /** Seats still free; absent when unlimited. */
  availableSeats?: number;
  waitlisted: number;
  confirmed: boolean;
  /** The signed-in participant's booking of this session, if any. */
  participantBooking?: ParticipantBooking;
  /** Name of the instructor leading the session, if any. */
  instructor?: string;
  /** For an appointment (booked in a free slot of the coach): where it takes place, how many, its video room. */
  format?: 'HOME' | 'REMOTE' | 'GYM';
  people?: number;
  meetingUrl?: string;
}

/** DONE: seat booked · PREBOOKED: seat held until the session's minimum is reached · WAITING: on the waiting list */
export type ParticipantBooking = 'DONE' | 'PREBOOKED' | 'WAITING';

/** Who is signed in, as told by `GET /api/me`. */
export interface Me {
  authenticated: boolean;
  name?: string;
  /** The account is linked to a participant, i.e. may book. */
  linked: boolean;
  /** Never a customer of the business: offered its trial (anonymous: true). */
  newcomer?: boolean;
  /** By whom their account here was closed: nothing can be done with it (not linked) until it is opened again. */
  closed?: 'CLIENT' | 'OWNER';
}

export type BookingAction =
  | { kind: 'sign-in' }
  | { kind: 'not-linked' }
  | { kind: 'book'; label: string }
  | { kind: 'cancel'; label: string };

/** What the participant can do with a session, given who they are and their booking. */
export function bookingActionFor(session: Session, me: Me): BookingAction {
  if (!me.authenticated) return { kind: 'sign-in' };
  if (!me.linked) return { kind: 'not-linked' };
  switch (session.participantBooking) {
    case 'DONE':
    case 'PREBOOKED':
      return { kind: 'cancel', label: t('booking.cancel') };
    case 'WAITING':
      return { kind: 'cancel', label: t('booking.leaveWaitingList') };
    default:
      return { kind: 'book', label: t(session.availableSeats === 0 ? 'booking.joinWaitingList' : 'booking.book') };
  }
}

/** How the participant's own booking reads, e.g. "You're booked". */
export function participantBookingLabel(session: Session): string | null {
  switch (session.participantBooking) {
    case 'DONE':
      return t('booking.youreBooked');
    case 'PREBOOKED': {
      const missing = Math.max(1, (session.minSeats ?? 0) - session.bookedSeats);
      return tp('booking.prebooked', missing);
    }
    case 'WAITING':
      return t('booking.waiting');
    default:
      return null;
  }
}

export type Availability =
  | { kind: 'full'; waitlisted: number }
  | { kind: 'needs-more'; missing: number; available?: number }
  | { kind: 'open'; available?: number };

/** What a participant needs to know at a glance: can I join, and will it take place? */
export function availabilityOf(session: Session): Availability {
  if (session.availableSeats === 0) {
    return { kind: 'full', waitlisted: session.waitlisted };
  }
  if (!session.confirmed && session.minSeats != null) {
    return {
      kind: 'needs-more',
      missing: Math.max(1, session.minSeats - session.bookedSeats),
      available: session.availableSeats,
    };
  }
  return { kind: 'open', available: session.availableSeats };
}

export function availabilityLabel(availability: Availability): string {
  switch (availability.kind) {
    case 'full':
      return availability.waitlisted > 0
        ? t('booking.fullWaiting', { n: availability.waitlisted })
        : t('booking.full');
    case 'needs-more':
      return t('booking.needsMore', { n: availability.missing });
    case 'open':
      return availability.available == null
        ? t('booking.open')
        : tp('booking.seatsLeft', availability.available);
  }
}

/** `18:00:00` → `18:00` */
export function shortTime(isoTime: string): string {
  return isoTime.slice(0, 5);
}
