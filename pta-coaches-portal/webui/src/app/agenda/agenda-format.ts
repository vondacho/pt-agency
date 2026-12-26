import { Key, t, tp } from '../i18n/i18n';
import { AgendaSession, CalendarSession, Participant, Venue } from './agenda.service';

/** "4 / 15" for a class, "One-to-one" or "2 people" for an appointment, "3 booked" without a maximum. */
export function seats(s: AgendaSession | CalendarSession): string {
  if (s.format) return s.people && s.people > 1 ? tp('agenda.people', s.people) : t('agenda.oneToOne');
  return s.maxSeats == null ? t('agenda.booked', { n: s.bookedSeats }) : `${s.bookedSeats} / ${s.maxSeats}`;
}

/** The place, after an appointment's format: "Online · Lausanne". */
export function where(s: AgendaSession | CalendarSession): string {
  const known = ['HOME', 'GYM', 'OUTDOOR', 'REMOTE'];
  const format = s.format && known.includes(s.format) ? t(`formats.${s.format}` as Key) : s.format;
  return s.format ? `${format} · ${s.location}` : s.location;
}

/** A participant's booking: booked, a pass to confirm, the waiting list. */
export function bookingStatus(p: Participant): string {
  return t(p.status === 'WAITING' ? 'agenda.statusWaiting' : p.status === 'PREBOOKED' ? 'agenda.statusPrebooked' : 'agenda.statusBooked');
}

/** A page with the venue's map: the business's own link, else OpenStreetMap's at its position. */
export function mapLink(venue: Venue): string | null {
  if (venue.mapUrl) return venue.mapUrl;
  const at = venue.position;
  return at ? `https://www.openstreetmap.org/?mlat=${at.latitude}&mlon=${at.longitude}#map=17/${at.latitude}/${at.longitude}` : null;
}
