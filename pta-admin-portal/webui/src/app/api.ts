import { HttpErrorResponse, HttpInterceptorFn } from '@angular/common/http';

import { en } from './i18n/en';
import { type Key, locale, t } from './i18n/i18n';

/** State-changing API calls carry the header the back office requires (protection from CSRF). */
export const ptaRequestHeader: HttpInterceptorFn = (request, next) =>
  request.method === 'GET' || !request.url.startsWith('/api/')
    ? next(request)
    : next(request.clone({ setHeaders: { 'X-PTA-Request': '1' } }));

/** The message to show for a failed call: in the page's language for the codes it knows, else the problem's detail. */
export function problemDetail(error: unknown): string {
  if (error instanceof HttpErrorResponse) {
    if (error.status === 401) return t('errors.expired');
    if (error.status === 403) return t('errors.forbidden');
    const { code, values } = (error.error ?? {}) as { code?: unknown; values?: Record<string, string> };
    if (typeof code === 'string' && Object.hasOwn(en.refusals, code)) return t(`refusals.${code}` as Key, values);
    const detail = (error.error as { detail?: unknown } | null)?.detail;
    if (typeof detail === 'string' && detail) return detail;
  }
  return t('errors.generic');
}

/** CHF 1,200.00 */
export function chf(amount: number | null | undefined): string {
  if (amount == null) return '';
  return new Intl.NumberFormat('de-CH', { style: 'currency', currency: 'CHF' }).format(amount);
}

/** 2026-12-01 → Tue 1 Dec 2026 */
export function day(iso: string | null | undefined, weekday = false): string {
  if (!iso) return '';
  const [y, m, d] = iso.split('-').map(Number);
  return new Date(Date.UTC(y, m - 1, d)).toLocaleDateString(locale(), {
    timeZone: 'UTC', day: 'numeric', month: 'short', year: 'numeric', ...(weekday ? { weekday: 'short' } : {}),
  });
}

/** 2026-11-27T09:00:00Z → 27 Nov 2026, 10:00 (local time) */
export function moment(iso: string | null | undefined): string {
  if (!iso) return '';
  return new Date(iso).toLocaleString(locale(), { day: 'numeric', month: 'short', year: 'numeric', hour: '2-digit', minute: '2-digit' });
}

/** 18:00:00 → 18:00 */
export function time(value: string | null | undefined): string {
  return value ? value.slice(0, 5) : '';
}

/** Today in the browser's time zone, as an ISO date. */
export function today(): string {
  return isoDate(new Date());
}

export function isoDate(date: Date): string {
  const pad = (n: number) => String(n).padStart(2, '0');
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}`;
}

/** The ISO date {@code days} after {@code iso}. */
export function plusDays(iso: string, days: number): string {
  const [y, m, d] = iso.split('-').map(Number);
  return isoDate(new Date(y, m - 1, d + days));
}

/** The Monday of the week of {@code iso}. */
export function mondayOf(iso: string): string {
  const [y, m, d] = iso.split('-').map(Number);
  const weekday = (new Date(y, m - 1, d).getDay() + 6) % 7;
  return plusDays(iso, -weekday);
}

/** An amount in a currency's minor unit (centimes), e.g. 15000 chf → CHF 150.00 */
export function money(minor: number | null | undefined, currency: string | null | undefined): string {
  if (minor == null || !currency) return '';
  return new Intl.NumberFormat(locale(), { style: 'currency', currency: currency.toUpperCase() }).format(minor / 100);
}
