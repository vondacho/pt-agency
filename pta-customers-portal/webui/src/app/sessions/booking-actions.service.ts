import { HttpClient, HttpErrorResponse, HttpInterceptorFn } from '@angular/common/http';
import { inject, Injectable, signal } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { en } from '../i18n/en';
import { Key, t } from '../i18n/i18n';

/** Marks state-changing API calls as coming from the SPA (CSRF protection, checked by pta-www). */
export const ptaRequestHeader: HttpInterceptorFn = (request, next) =>
  request.method === 'GET' || !request.url.startsWith('/api/')
    ? next(request)
    : next(request.clone({ setHeaders: { 'X-PTA-Request': '1' } }));

export interface BookingResult {
  session: string;
  status: 'DONE' | 'PREBOOKED' | 'WAITING';
}

/**
 * Books and cancels on behalf of the signed-in participant (identified by the server, never by the SPA).
 * {@link changes} counts the bookings and cancellations made: what lists the participant's bookings follows it.
 */
@Injectable({ providedIn: 'root' })
export class BookingActions {
  private readonly http = inject(HttpClient);
  private readonly changed = signal(0);
  readonly changes = this.changed.asReadonly();

  async book(session: string): Promise<BookingResult> {
    const result = await firstValueFrom(this.http.post<BookingResult>(`/api/sessions/${session}/booking`, null));
    this.changed.update(n => n + 1);
    return result;
  }

  async cancel(session: string): Promise<void> {
    await firstValueFrom(this.http.delete<void>(`/api/sessions/${session}/booking`));
    this.changed.update(n => n + 1);
  }
}

/** The code of a refusal, to say it in the participant's language. */
export function refusalCode(error: unknown): string | undefined {
  const code = error instanceof HttpErrorResponse ? (error.error as { code?: unknown } | null)?.code : undefined;
  return typeof code === 'string' ? code : undefined;
}

/** Why the server refused, in the visitor's language: by its code, else a general message, never the server's English. */
export function problemDetail(error: unknown): string {
  if (error instanceof HttpErrorResponse) {
    if (error.status === 401) return t('common.sessionExpired');
    const code = refusalCode(error);
    if (code && Object.hasOwn(en.refusals, code)) {
      return t(`refusals.${code}` as Key, (error.error as { values?: Record<string, string | number> }).values);
    }
    if (error.status === 502) return t('refusals.Unavailable');
  }
  return t('common.failed');
}
