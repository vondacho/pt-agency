import type { ErrorRequestHandler } from 'express';
import { log } from './log.ts';

const TITLES: Record<number, string> = {
  400: 'Bad Request',
  401: 'Unauthorized',
  403: 'Forbidden',
  404: 'Not Found',
  405: 'Method Not Allowed',
  409: 'Conflict',
  413: 'Request Entity Too Large',
  415: 'Unsupported Media Type',
  422: 'Unprocessable Content',
  500: 'Internal Server Error',
  502: 'Bad Gateway',
  503: 'Service Unavailable',
};

/**
 * A problem document (RFC 9457) for the SPA: {@code title}, {@code status}, {@code detail} said to the user, and the
 * service's {@code code} when the SPA says it in the user's language, with the {@code values} it says (e.g. hours).
 */
export class Problem extends Error {
  constructor(
    readonly status: number,
    readonly detail: string,
    readonly code?: string,
    readonly values?: Record<string, string | number>,
  ) {
    super(detail);
  }

  body(): Record<string, unknown> {
    const body: Record<string, unknown> = { title: TITLES[this.status] ?? 'Error', status: this.status, detail: this.detail };
    if (this.code) body.code = this.code;
    if (this.values) body.values = this.values;
    return body;
  }
}

export function problem(status: number, detail: string, code?: string): Problem {
  return new Problem(status, detail, code);
}

/** A service's answer other than 2xx: its status and its body (JSON when it gave JSON, else text). */
export class ServiceError extends Error {
  constructor(
    readonly service: string,
    readonly status: number,
    readonly body: unknown,
  ) {
    super(`${service} answered ${status}`);
  }

  /** The service's own explanation ({@code detail} of its problem document), when it gave one. */
  detail(): string | undefined {
    const detail = (this.body as { detail?: unknown } | null)?.detail;
    return typeof detail === 'string' && detail.trim() ? detail : undefined;
  }

  /** The service's problem code, when it gave one. */
  code(): string | undefined {
    const code = (this.body as { code?: unknown } | null)?.code;
    return typeof code === 'string' ? code : undefined;
  }
}

/** A service that could not answer at all: unreachable, too slow. */
export class ServiceUnavailable extends Error {
  constructor(
    readonly service: string,
    cause: unknown,
  ) {
    super(`${service} unavailable: ${cause instanceof Error ? cause.message : String(cause)}`);
  }
}

export function isStatus(failure: unknown, status: number): boolean {
  return failure instanceof ServiceError && failure.status === status;
}

/**
 * The service's answer for the user: a client error becomes the message {@code messages} gives for its status (a
 * generic one when none), a problem of ours stays as it is, anything else means the service is unavailable (502).
 */
export function relay(failure: unknown, messages: (status: number) => string | null | undefined, unavailable: string): Problem {
  if (failure instanceof Problem && failure.status < 500) return failure;
  if (failure instanceof ServiceError && failure.status < 500) {
    return problem(failure.status, messages(failure.status) ?? 'The request is not valid.');
  }
  log.warn(`service unavailable (${unavailable}): ${String(failure)}`);
  return problem(502, unavailable);
}

/**
 * The service's answer for the user, keeping its own explanation: a client error keeps the service's {@code detail}
 * (e.g. why a quota cannot go down), anything else means the service is unavailable.
 */
export function relayDetail(failure: unknown, unavailable: string): Problem {
  if (failure instanceof Problem && failure.status < 500) return failure;
  if (failure instanceof ServiceError && failure.status < 500) {
    return problem(failure.status, failure.detail() ?? (failure.status === 404 ? 'Not found.' : 'The request is not valid.'));
  }
  log.warn(`service unavailable (${unavailable}): ${String(failure)}`);
  return problem(502, unavailable);
}

/** Answers problems as problem documents; a request the server cannot read is a 400, anything else a 500. */
export const problems: ErrorRequestHandler = (error, _req, res, next) => {
  if (res.headersSent) return next(error);
  let answer: Problem;
  if (error instanceof Problem) {
    answer = error;
  } else if (typeof error?.status === 'number' && error.status >= 400 && error.status < 500) {
    // the body parser's: unreadable JSON, too large, ...
    answer = problem(error.status, error.status === 413 ? 'The request is too large.' : 'The request is not valid.');
  } else {
    log.error(`request failed: ${error?.stack ?? String(error)}`);
    answer = problem(500, 'Something went wrong.');
  }
  res.status(answer.status).type('application/problem+json').send(JSON.stringify(answer.body()));
};
