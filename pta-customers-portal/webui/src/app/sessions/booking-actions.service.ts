import { HttpClient, HttpErrorResponse, HttpInterceptorFn } from '@angular/common/http';
import { inject, Injectable, signal } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { t } from '../i18n/i18n';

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

/** The problem detail sent by pta-www, or a generic message. */
export function problemDetail(error: unknown): string {
  if (error instanceof HttpErrorResponse) {
    if (error.status === 401) return t('common.sessionExpired');
    const { detail, code } = (error.error ?? {}) as { detail?: unknown; code?: unknown };
    if (code === 'FreePassReserved') return t('common.freePassReserved');
    if (typeof detail === 'string' && detail) return detail;
  }
  return t('common.failed');
}
