import { time } from '../api';
import { t, tp } from '../i18n/i18n';
import { longDay } from '@pta/webui-kit/calendar';
import type { Session } from './sessions.service';

/** What shows at a glance, as on the customer site: full, below its minimum, or open. */
export type Kind = 'full' | 'needs-more' | 'open';

export function kindOf(session: Session): Kind {
  if (session.availableSeats === 0) return 'full';
  return !session.confirmed && session.minSeats != null ? 'needs-more' : 'open';
}

export function availabilityLabel(session: Session): string {
  switch (kindOf(session)) {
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
    t('agenda.fromTo', { day: longDay(session.day), start: time(session.start), stop: time(session.stop) }),
    session.location,
    session.instructor || t('assign.toAssign'),
    availabilityLabel(session),
    ...(session.short ? [t('sessions.short', { what: session.short })] : []),
  ].join(', ');
}
