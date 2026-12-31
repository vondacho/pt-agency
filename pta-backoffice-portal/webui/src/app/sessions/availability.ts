import { time } from '../api';
import { locale, t, tp } from '../i18n/i18n';
import { longDay } from '@pta/webui-kit/calendar';
import type { Session } from './sessions.service';

/** What shows at a glance, as on the customer site: full, below its minimum, or open; or a client's personal training. */
export type Kind = 'full' | 'needs-more' | 'open' | 'training' | 'being-paid';

/** Booked by a client in a coach's free slot, not planned by the business. */
export function isTraining(session: Session): boolean {
  return session.format != null;
}

/** Nobody leads it, and someone can be given to it: not while its client is paying. */
export function isToAssign(session: Session): boolean {
  return !session.instructor && !session.heldUntil;
}

/** Whose personal training it is, as far as one may know. */
export function clientOf(session: Session): string {
  return session.clientFormer ? t('customer.former') : session.clientName ?? '';
}

/** Where, without the address of a client's home. */
export function placeOf(session: Session): string {
  return session.format === 'HOME' || session.format === 'REMOTE' ? t(`training.formats.${session.format}`) : session.location;
}

/** One coach for one client, or a few: understood in every language. */
export function oneTo(session: Session): string {
  return `1:${session.people ?? 1}`;
}

/** The time of an instant, here. */
export function clock(instant: string): string {
  return new Date(instant).toLocaleTimeString(locale(), { hour: '2-digit', minute: '2-digit' });
}

export function kindOf(session: Session): Kind {
  if (session.heldUntil) return 'being-paid';
  if (isTraining(session)) return 'training';
  if (session.availableSeats === 0) return 'full';
  return !session.confirmed && session.minSeats != null ? 'needs-more' : 'open';
}

export function availabilityLabel(session: Session): string {
  switch (kindOf(session)) {
    case 'being-paid':
      return t('training.beingPaid', { time: clock(session.heldUntil!) });
    case 'training':
      return t('training.label');
    case 'full':
      return session.waitlisted > 0 ? t('agenda.fullWaiting', { n: session.waitlisted }) : t('agenda.full');
    case 'needs-more':
      return t('agenda.needsMore', { n: Math.max(1, session.minSeats! - session.bookedSeats) });
    case 'open':
      return session.availableSeats == null ? t('agenda.open') : tp('agenda.seatsLeft', session.availableSeats);
  }
}

/** Everything a block of the agenda conveys visually, for screen readers. */
export function describe(session: Session): string {
  return [
    session.title,
    ...(clientOf(session) ? [t('training.for', { name: clientOf(session) })] : []),
    t('agenda.fromTo', { day: longDay(session.day), start: time(session.start), stop: time(session.stop) }),
    placeOf(session),
    session.instructor || (session.heldUntil ? '' : t('assign.toAssign')),
    availabilityLabel(session),
    ...(session.short ? [t('sessions.short', { what: session.short })] : []),
  ].filter(Boolean).join(', ');
}
