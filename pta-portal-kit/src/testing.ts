import type { AddressInfo } from 'node:net';
import type { Server } from 'node:http';
import express from 'express';
import { MEMBERSHIPS_CLAIM } from './memberships.ts';

/** What a stubbed service answers. */
export interface Reply {
  status?: number;
  /** a JSON body */
  json?: unknown;
  /** a raw body, with its type */
  body?: Buffer | string;
  type?: string;
  headers?: Record<string, string>;
  /** milliseconds before answering */
  delay?: number;
}

/** A request a stubbed service received. */
export interface Recorded {
  method: string;
  path: string;
  query: URLSearchParams;
  headers: Record<string, string | string[] | undefined>;
  /** the JSON sent, parsed; the raw bytes otherwise */
  body: any;
  raw: Buffer;
}

type Answer = Reply | ((request: Recorded) => Reply);

interface Route {
  method: string;
  path: string | RegExp;
  answer: Answer;
  query?: Record<string, string>;
}

/**
 * A service of the platform, faked for a test (as WireMock did): it answers what the test tells it, the last route
 * matching first, 404 otherwise, and records what it received.
 */
export class Stub {
  readonly requests: Recorded[] = [];
  private routes: Route[] = [];

  private constructor(
    private readonly server: Server,
    readonly url: string,
  ) {}

  static async start(): Promise<Stub> {
    const app = express();
    app.use(express.raw({ type: () => true, limit: '20mb' }));
    let stub: Stub | undefined;
    app.use((req, res) => stub!.handle(req, res));
    const server = await new Promise<Server>((resolve) => {
      const s = app.listen(0, '127.0.0.1', () => resolve(s));
    });
    stub = new Stub(server, `http://127.0.0.1:${(server.address() as AddressInfo).port}`);
    return stub;
  }

  /** Answers {@code method path} (the path without query; a RegExp matches it), optionally only with this query. */
  on(method: string, path: string | RegExp, answer: Answer, query?: Record<string, string>): this {
    this.routes.push({ method: method.toUpperCase(), path, answer, query });
    return this;
  }

  /** The requests received for {@code method path}. */
  received(method: string, path: string | RegExp): Recorded[] {
    return this.requests.filter((r) => r.method === method.toUpperCase()
      && (typeof path === 'string' ? r.path === path : path.test(r.path)));
  }

  reset(): void {
    this.routes = [];
    this.requests.length = 0;
  }

  close(): Promise<void> {
    this.server.closeAllConnections();
    return new Promise((resolve) => this.server.close(() => resolve()));
  }

  private async handle(req: express.Request, res: express.Response): Promise<void> {
    const raw = Buffer.isBuffer(req.body) ? req.body : Buffer.alloc(0);
    const type = req.get('content-type') ?? '';
    let body: unknown = raw;
    if (type.includes('json') && raw.length) {
      try {
        body = JSON.parse(raw.toString('utf8'));
      } catch {
        body = raw.toString('utf8');
      }
    }
    const query = new URL(req.originalUrl, 'http://stub').searchParams;
    const recorded: Recorded = { method: req.method, path: req.path, query, headers: req.headers, body, raw };
    this.requests.push(recorded);
    const route = [...this.routes].reverse().find((r) => r.method === req.method
      && (typeof r.path === 'string' ? r.path === req.path : r.path.test(req.path))
      && (!r.query || Object.entries(r.query).every(([k, v]) => query.get(k) === v)));
    if (!route) {
      res.status(404).type('text/plain').send(`no stub for ${req.method} ${req.originalUrl}`);
      return;
    }
    const reply = typeof route.answer === 'function' ? route.answer(recorded) : route.answer;
    if (reply.delay) await new Promise((resolve) => setTimeout(resolve, reply.delay));
    res.status(reply.status ?? 200);
    for (const [name, value] of Object.entries(reply.headers ?? {})) res.setHeader(name, value);
    if (reply.json !== undefined) {
      res.type(reply.type ?? 'application/json').send(JSON.stringify(reply.json));
    } else if (reply.body !== undefined) {
      res.type(reply.type ?? 'application/octet-stream').send(reply.body);
    } else {
      res.end();
    }
  }
}

/** pta-tenant's answer for a business, as the registry returns it. */
export function tenantJson(id: string, name: string, extra: Record<string, unknown> = {}): Record<string, unknown> {
  return { id, name, status: 'ACTIVE', currency: 'CHF', offerings: [], brand: {}, ...extra };
}

/**
 * The roles claim of someone with these roles at these businesses (e.g. {@code {'luisa-castaneda': ['coach']}}) and
 * these platform roles, as Zitadel writes it in the ID token.
 */
export function rolesClaim(memberships: Record<string, string[]>, platform: string[] = []): Record<string, unknown> {
  const keys = [...Object.entries(memberships).flatMap(([b, roles]) => roles.map((r) => `${b}:${r}`)), ...platform];
  return { [MEMBERSHIPS_CLAIM]: Object.fromEntries(keys.map((k) => [k, { '1': 'platform' }])) };
}
