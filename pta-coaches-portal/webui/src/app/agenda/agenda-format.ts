import { Key, t, tp } from '../i18n/i18n';
import { AgendaSession, CalendarSession, Participant } from './agenda.service';

/** "4 / 15" for a class, "One-to-one" or "2 people" for an appointment, "3 booked" without a maximum. */
export function seats(s: AgendaSession | CalendarSession): string {
  if (s.format) return s.people && s.people > 1 ? tp('agenda.people', s.people) : t('agenda.oneToOne');
  return s.maxSeats == null ? t('agenda.booked', { n: s.bookedSeats }) : `${s.bookedSeats} / ${s.maxSeats}`;
}

/** What pta-booking calls the place of an appointment by video: its format says it already, in the coach's language. */
const NO_PLACE = 'Online';

/** The place, after an appointment's format: "At home · Rue du Lac 3"; by video, "Online" alone. */
export function where(s: AgendaSession | CalendarSession): string {
  const known = ['HOME', 'GYM', 'OUTDOOR', 'REMOTE'];
  const format = s.format && known.includes(s.format) ? t(`formats.${s.format}` as Key) : s.format;
  if (s.format === 'REMOTE' && s.location === NO_PLACE) return format!;
  return s.format ? `${format} · ${s.location}` : s.location;
}

/** A participant's booking: booked, a pass to confirm, the waiting list. */
export function bookingStatus(p: Participant): string {
  return t(p.status === 'WAITING' ? 'agenda.statusWaiting' : p.status === 'PREBOOKED' ? 'agenda.statusPrebooked' : 'agenda.statusBooked');
}
