import { createHash } from 'node:crypto';
import { existsSync, readFileSync } from 'node:fs';
import type { Server } from 'node:http';
import { join, resolve } from 'node:path';
import express, { type Express, type NextFunction, type Request, type Response } from 'express';
import { createProxyMiddleware } from 'http-proxy-middleware';
import { log } from './log.ts';
import { withoutNulls } from './json.ts';
import { problem, problems } from './problems.ts';

/** The header the SPA sets on every request: a cross-site page cannot send it without a CORS preflight. */
export const REQUEST_HEADER = 'X-PTA-Request';


/** What an answer that is no page may do: nothing but show itself. */
const NO_PAGE = "default-src 'none'; img-src 'self' data:; style-src 'unsafe-inline'; base-uri 'none'; form-action 'none'; frame-ancestors 'none'";

/**
 * What a page may do ({@code index}): run the portal's own scripts and those written in it, as they were built; show the
 * portal's own pictures and the map server's ({@code tiles}); talk to the portal. Styles may be written in the page:
 * Angular adds the components' as it shows them.
 */
export function pagePolicy(index: string, tiles?: string): string {
  const scripts = [...index.matchAll(/<script>([\s\S]*?)<\/script>/g)]
    .map(([, script]) => `'sha256-${createHash('sha256').update(script).digest('base64')}'`);
  // the map server's address may leave its first name to Leaflet: https://{s}.tiles.example
  const map = tiles?.match(/^https?:\/\/[^/]+/)?.[0].replace(/\{s\}/, '*');
  return Object.entries({
    'default-src': ["'none'"],
    'script-src': ["'self'", ...scripts],
    'style-src': ["'self'", "'unsafe-inline'"],
    'img-src': ["'self'", 'data:', 'blob:', ...(map ? [map] : [])],
    'media-src': ["'self'"],
    'font-src': ["'self'"],
    'connect-src': ["'self'"],
    'manifest-src': ["'self'"],
    'base-uri': ["'self'"],
    'form-action': ["'self'"],
    'frame-ancestors': ["'none'"],
  }).map(([what, from]) => `${what} ${from.join(' ')}`).join('; ');
}

/**
 * A portal's Express application: behind a proxy when told (its X-Forwarded-* headers then give the scheme and host),
 * nulls left out of the JSON, and each request with its context ({@code req.pta}). No answer is shown inside another
 * site, nor taken for anything but its type; one that is no page runs nothing (a drawing somebody uploaded, opened on
 * its own, could).
 */
export function portalApp(behindProxy: boolean): Express {
  const app = express();
  app.disable('x-powered-by');
  app.set('trust proxy', behindProxy);
  app.set('json replacer', withoutNulls);
  app.set('query parser', 'simple');
  app.use((req, res, next) => {
    req.pta = {};
    res.set({
      'Content-Security-Policy': NO_PAGE,
      'X-Frame-Options': 'DENY',
      'X-Content-Type-Options': 'nosniff',
      'Referrer-Policy': 'strict-origin-when-cross-origin',
    });
    next();
  });
  return app;
}

/**
 * State-changing calls must carry the {@value REQUEST_HEADER} header, which the SPA sets on every request: together with
 * the Lax session cookie, this protects the users' actions from CSRF.
 */
export function requireRequestHeader(req: Request, _res: Response, next: NextFunction): void {
  next(needsRequestHeader(req) ? problem(403, `Missing ${REQUEST_HEADER} header.`) : undefined);
}

export function needsRequestHeader(req: Request): boolean {
  return !['GET', 'HEAD', 'OPTIONS'].includes(req.method) && req.get(REQUEST_HEADER) !== '1';
}

/** What is left of the API: 404, then problems as problem documents. */
export function apiEnd(app: Express | express.Router): void {
  app.use((_req: Request, _res: Response, next: NextFunction) => next(problem(404, 'Not found.')));
  app.use(problems);
}

const UUID = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;

/** A UUID of the path or query, in lower case; 404 when it is not one (as JAX-RS did). */
export function uuid(value: unknown): string {
  if (typeof value !== 'string' || !UUID.test(value)) throw problem(404, 'Not found.');
  return value.toLowerCase();
}

/** An optional UUID of the query: undefined when absent, 404 when not a UUID. */
export function optionalUuid(value: unknown): string | undefined {
  return value === undefined || value === '' ? undefined : uuid(value);
}

const DATE = /^\d{4}-\d{2}-\d{2}$/;

/** An optional date of the query (yyyy-mm-dd): undefined when absent, 404 when not a date (as JAX-RS did). */
export function optionalDate(value: unknown): string | undefined {
  if (value === undefined || value === '') return undefined;
  if (typeof value !== 'string' || !DATE.test(value) || Number.isNaN(Date.parse(value))) throw problem(404, 'Not found.');
  return value;
}

/** A query parameter as text: undefined when absent, the first when repeated. */
export function text(value: unknown): string | undefined {
  if (Array.isArray(value)) return text(value[0]);
  return typeof value === 'string' ? value : undefined;
}

/** A query parameter that may be repeated, as a list. */
export function list(value: unknown): string[] {
  if (value === undefined) return [];
  return (Array.isArray(value) ? value : [value]).map(String);
}

/** Text left out when blank. */
export function blankToUndefined(value: unknown): string | undefined {
  return typeof value === 'string' && value.trim() ? value : undefined;
}

/** A query flag: true for "true" (case aside), as JAX-RS read a boolean. */
export function flag(value: unknown): boolean {
  return text(value)?.toLowerCase() === 'true';
}

/** Today in the server's time zone, yyyy-mm-dd. */
export function today(at = new Date()): string {
  return localDate(at);
}

export function localDate(at: Date): string {
  const pad = (n: number) => String(n).padStart(2, '0');
  return `${at.getFullYear()}-${pad(at.getMonth() + 1)}-${pad(at.getDate())}`;
}

/** The day {@code days} after {@code date} (yyyy-mm-dd). */
export function plusDays(date: string, days: number): string {
  const [y, m, d] = date.split('-').map(Number);
  return localDate(new Date(y, m - 1, d + days));
}

export interface SpaOptions {
  /** the Angular build (dist/webui/browser) */
  dist: string;
  /** in development, the Angular dev server everything else is passed to (live reload included) */
  devServer?: string;
  /** the map server's tiles ({@link mapSettings}), for a portal with maps */
  tiles?: string;
}

/**
 * The SPA: its files, and its index for any other path (its routes), never cached; or, in development, the Angular
 * dev server, whose pages have no policy: it adds scripts of its own.
 */
export function spa(app: Express, options: SpaOptions): void {
  if (options.devServer) {
    app.use((_req, res, next) => {
      res.removeHeader('Content-Security-Policy');
      next();
    });
    app.use(createProxyMiddleware({ target: options.devServer, changeOrigin: true, ws: true }));
    return;
  }
  // sendFile needs an absolute path: a relative one is the working directory's
  const dist = resolve(options.dist);
  const index = join(dist, 'index.html');
  const built = existsSync(index);
  if (!built) log.warn(`no SPA at ${dist}: build it (npm run build)`);
  const policy = pagePolicy(built ? readFileSync(index, 'utf8') : '', options.tiles);
  app.use(express.static(dist, {
    index: false,
    setHeaders(res, path) {
      // the Angular build names its scripts and styles by their content
      if (/-[\w-]{8}\.(js|css)$/.test(path)) res.setHeader('Cache-Control', 'public, max-age=31536000, immutable');
    },
  }));
  app.use((req, res, next) => {
    if (req.method !== 'GET' && req.method !== 'HEAD') return next();
    res.setHeader('Cache-Control', 'no-cache');
    res.setHeader('Content-Security-Policy', policy);
    res.sendFile(index, (failure) => failure && next(failure));
  });
}

export interface ServeOptions {
  name: string;
  port: number;
  host?: string;
  /** the health checks' port ({@code /q/health}, {@code /q/health/live}, {@code /q/health/ready}) */
  managementPort?: number;
  managementHost?: string;
}

/** Listens, with health checks on the management port, until SIGTERM or SIGINT. */
export function serve(app: Express, options: ServeOptions): Server {
  const server = app.listen(options.port, options.host ?? '0.0.0.0', () =>
    log.info(`${options.name} listening on http://${options.host ?? '0.0.0.0'}:${options.port}`));
  let management: Server | undefined;
  if (options.managementPort) {
    const health = express();
    health.disable('x-powered-by');
    health.get(['/q/health', '/q/health/live', '/q/health/ready', '/q/health/started'], (_req, res) => {
      res.json({ status: 'UP', checks: [] });
    });
    management = health.listen(options.managementPort, options.managementHost ?? '0.0.0.0');
  }
  const stop = (signal: string) => {
    log.info(`${options.name} stopping (${signal})`);
    management?.close();
    server.close(() => process.exit(0));
    server.closeAllConnections();
    setTimeout(() => process.exit(0), 5000).unref();
  };
  process.once('SIGTERM', () => stop('SIGTERM'));
  process.once('SIGINT', () => stop('SIGINT'));
  return server;
}

/** An environment variable, trimmed; the default when absent or blank. */
export function env(name: string, fallback?: string): string | undefined {
  const value = process.env[name]?.trim();
  return value ? value : fallback;
}

/** A required environment variable in production; the development default otherwise. */
export function required(name: string, devDefault: string): string {
  const value = env(name);
  if (value) return value;
  if (process.env.NODE_ENV === 'production') throw new Error(`${name} is required`);
  return devDefault;
}

/** A comma-separated list. */
export function csv(value: string | undefined): string[] {
  return (value ?? '').split(',').map((s) => s.trim()).filter((s) => s.length > 0);
}

const TIME = /^([01]\d|2[0-3]):[0-5]\d(:[0-5]\d(\.\d+)?)?$/;
const INVALID = 'The request is not valid.';

/** A date of a JSON body (yyyy-mm-dd): undefined when absent or null, 400 when not a date (as Jackson did). */
export function bodyDate(value: unknown): string | undefined {
  if (value === undefined || value === null) return undefined;
  if (typeof value !== 'string' || !DATE.test(value) || Number.isNaN(Date.parse(value))) throw problem(400, INVALID);
  return value;
}

/** A time of day of a JSON body (hh:mm or hh:mm:ss): undefined when absent or null, 400 otherwise. */
export function bodyTime(value: unknown): string | undefined {
  if (value === undefined || value === null) return undefined;
  if (typeof value !== 'string' || !TIME.test(value)) throw problem(400, INVALID);
  return value;
}

/** A UUID of a JSON body: undefined when absent or null, 400 when not a UUID. */
export function bodyUuid(value: unknown): string | undefined {
  if (value === undefined || value === null) return undefined;
  if (typeof value !== 'string' || !UUID.test(value)) throw problem(400, INVALID);
  return value.toLowerCase();
}

/** A number of a JSON body: undefined when absent or null, 400 otherwise. */
export function bodyNumber(value: unknown): number | undefined {
  if (value === undefined || value === null) return undefined;
  if (typeof value !== 'number' || !Number.isFinite(value)) throw problem(400, INVALID);
  return value;
}

/** A text of a JSON body: undefined when absent or null, 400 when not text. */
export function bodyText(value: unknown): string | undefined {
  if (value === undefined || value === null) return undefined;
  if (typeof value !== 'string') throw problem(400, INVALID);
  return value;
}

/** A list of texts of a JSON body: undefined when absent or null, 400 otherwise. */
export function bodyTexts(value: unknown): string[] | undefined {
  if (value === undefined || value === null) return undefined;
  if (!Array.isArray(value) || value.some((v) => typeof v !== 'string')) throw problem(400, INVALID);
  return value;
}

/** The seconds a time of day is at, to compare times. */
export function secondsOf(time: string): number {
  const [h, m, s] = time.split(':').map(Number);
  return h * 3600 + m * 60 + (s || 0);
}
