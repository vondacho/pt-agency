import { mondayOf, plusDays } from '../api';
import { locale } from '../i18n/i18n';

/** How many sessions a series may have, as pta-booking sets it. */
export const MAX_SESSIONS = 104;

export type End = { count: number } | { until: string };

/** The weekday of an ISO date, 0 for Monday. */
export function weekdayOf(iso: string): number {
  const [y, m, d] = iso.split('-').map(Number);
  return (new Date(y, m - 1, d).getDay() + 6) % 7;
}

/** Monday to Sunday, short, in the current language. */
export function weekdayNames(): string[] {
  const format = new Intl.DateTimeFormat(locale(), { weekday: 'short', timeZone: 'UTC' });
  // 5 January 2026 is a Monday
  return Array.from({ length: 7 }, (_, i) => format.format(new Date(Date.UTC(2026, 0, 5 + i))));
}

/**
 * The days a session takes place: these weekdays (0: Monday), every so many weeks, from {@code first} on (the week of
 * {@code first} being the first one), so many times or until a day (included). None while the rule is incomplete; one
 * more than {@link MAX_SESSIONS} when there are too many.
 */
export function repeatedDates(first: string, weekdays: readonly number[], every: number, end: End): string[] {
  if (!first || !weekdays.length || !Number.isInteger(every) || every < 1) return [];
  const limit = 'count' in end ? Math.min(Number.isInteger(end.count) ? end.count : 0, MAX_SESSIONS + 1) : MAX_SESSIONS + 1;
  const last = 'until' in end ? end.until : null;
  if (limit < 1 || last === '') return [];
  const inWeek = [...weekdays].sort((a, b) => a - b);
  const dates: string[] = [];
  for (let monday = mondayOf(first); ; monday = plusDays(monday, 7 * every)) {
    for (const weekday of inWeek) {
      const date = plusDays(monday, weekday);
      if (last !== null && date > last) return dates;
      if (date >= first) dates.push(date);
      if (dates.length === limit) return dates;
    }
  }
}
