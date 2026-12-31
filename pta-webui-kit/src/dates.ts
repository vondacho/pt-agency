/**
 * Days as ISO local dates (`YYYY-MM-DD`), and how the lists write them. Dates are handled in the person's local time
 * zone: never through `toISOString()`, which shifts to UTC. Names of days and months are in the current language.
 */

import { locale } from './i18n';

export function today(now: Date = new Date()): string {
  return isoDate(now);
}

export function addDays(from: string, days: number): string {
  const date = parse(from);
  date.setDate(date.getDate() + days);
  return isoDate(date);
}

/** Monday of the week the date belongs to (weeks run Monday to Sunday). */
export function startOfWeek(isoDate: string): string {
  const mondayBased = (parse(isoDate).getDay() + 6) % 7;
  return addDays(isoDate, -mondayBased);
}

/** 2026-12-01 → 1 Dec 2026, or Tue 1 Dec 2026 */
export function day(isoDate: string | null | undefined, weekday = false): string {
  if (!isoDate) return '';
  return parse(isoDate).toLocaleDateString(locale(), {
    day: 'numeric', month: 'short', year: 'numeric', ...(weekday ? { weekday: 'short' } : {}),
  });
}

/** 2026-11-27T09:00:00Z → 27 Nov 2026, 10:00 (local time) */
export function moment(instant: string | null | undefined): string {
  if (!instant) return '';
  return new Date(instant).toLocaleString(locale(), { day: 'numeric', month: 'short', year: 'numeric', hour: '2-digit', minute: '2-digit' });
}

/** 18:00:00 → 18:00 */
export function time(isoTime: string | null | undefined): string {
  return isoTime ? isoTime.slice(0, 5) : '';
}

/** Midnight of the day, in local time. */
export function parse(isoDate: string): Date {
  const [year, month, day] = isoDate.split('-').map(Number);
  return new Date(year, month - 1, day);
}

/** The day of the moment, in local time, as an ISO date. */
export function isoDate(date: Date): string {
  const pad = (n: number) => String(n).padStart(2, '0');
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}`;
}
