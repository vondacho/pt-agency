import { HttpErrorResponse, HttpInterceptorFn } from '@angular/common/http';

import { say, speaksOf, type Values } from './i18n';

/** State-changing API calls carry the header the portals' servers require (protection from CSRF). */
export const ptaRequestHeader: HttpInterceptorFn = (request, next) =>
  request.method === 'GET' || !request.url.startsWith('/api/')
    ? next(request)
    : next(request.clone({ setHeaders: { 'X-PTA-Request': '1' } }));

/**
 * The message to show for a failed call: in the page's language for the codes the portal knows (`refusals`), else the
 * problem's detail.
 */
export function problemDetail(error: unknown): string {
  if (error instanceof HttpErrorResponse) {
    if (error.status === 401) return say('errors.expired');
    if (error.status === 403) return say('errors.forbidden');
    const { code, detail, values } = (error.error ?? {}) as { code?: unknown; detail?: unknown; values?: Values };
    if (typeof code === 'string' && speaksOf(`refusals.${code}`)) return say(`refusals.${code}`, values);
    if (typeof detail === 'string' && detail) return detail;
  }
  return say('errors.generic');
}
