import { HttpErrorResponse, HttpInterceptorFn } from '@angular/common/http';

/** State-changing API calls carry the header the back office requires (protection from CSRF). */
export const ptaRequestHeader: HttpInterceptorFn = (request, next) =>
  request.method === 'GET' || !request.url.startsWith('/api/')
    ? next(request)
    : next(request.clone({ setHeaders: { 'X-PTA-Request': '1' } }));

/** The message to show for a failed call: the problem's detail, when the back office gives one. */
export function problemDetail(error: unknown): string {
  if (error instanceof HttpErrorResponse) {
    if (error.status === 401) return 'Your session has expired. Please reload the page to sign in again.';
    if (error.status === 403) return 'You are not allowed to do this.';
    const detail = (error.error as { detail?: unknown } | null)?.detail;
    if (typeof detail === 'string' && detail) return detail;
  }
  return 'Something went wrong. Please try again.';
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
  return new Date(Date.UTC(y, m - 1, d)).toLocaleDateString('en-GB', {
    timeZone: 'UTC', day: 'numeric', month: 'short', year: 'numeric', ...(weekday ? { weekday: 'short' } : {}),
  });
}

/** 2026-11-27T09:00:00Z → 27 Nov 2026, 10:00 (local time) */
export function moment(iso: string | null | undefined): string {
  if (!iso) return '';
  return new Date(iso).toLocaleString('en-GB', { day: 'numeric', month: 'short', year: 'numeric', hour: '2-digit', minute: '2-digit' });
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
  return new Intl.NumberFormat('de-CH', { style: 'currency', currency: currency.toUpperCase() }).format(minor / 100);
}
