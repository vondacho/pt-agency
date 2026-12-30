import { withoutNulls } from './json.ts';
import { ServiceError, ServiceUnavailable } from './problems.ts';

/** The header naming the business a call is for: each service serves every business, one request at a time. */
export const TENANT_HEADER = 'X-PTA-Tenant';

let caller: Record<string, string> = {};

/**
 * Who calls the platform's services from now on, and the key that proves it (pta-common, CallerKeys): the whole portal,
 * said once as it starts. Without a key, nothing is said: a service in development asks nobody.
 */
export function callsAs(name: string, key: string | undefined): void {
  caller = key ? { 'X-PTA-Caller': name, 'X-PTA-Caller-Key': key } : {};
}

export type Query = Record<string, string | number | boolean | readonly (string | number)[] | null | undefined>;

export interface CallOptions {
  query?: Query;
  /** JSON sent; with {@code bytes}, the raw body instead */
  body?: unknown;
  bytes?: { contentType: string; data: Buffer };
  /** the business the call is for ({@value TENANT_HEADER}); none for the platform's queries and pta-tenant */
  tenant?: string;
  headers?: Record<string, string>;
  /** milliseconds; the service's own otherwise */
  timeout?: number;
}

/** A file a service answered with. */
export interface Bytes {
  contentType: string;
  data: Buffer;
}

/**
 * A service of the platform, reached at its base URL: JSON in and out, its errors as {@link ServiceError}, and
 * {@link ServiceUnavailable} when it does not answer in time.
 */
export class Service {
  readonly baseUrl: string;

  constructor(
    readonly name: string,
    baseUrl: string,
    readonly timeout = 7000,
    /** false for what is not the platform's own (Zitadel): the portal's key is not its business */
    private readonly signed = true,
  ) {
    this.baseUrl = baseUrl.replace(/\/+$/, '');
  }

  get<T = any>(path: string, options: CallOptions = {}): Promise<T> {
    return this.call('GET', path, options);
  }

  post<T = any>(path: string, options: CallOptions = {}): Promise<T> {
    return this.call('POST', path, options);
  }

  put<T = any>(path: string, options: CallOptions = {}): Promise<T> {
    return this.call('PUT', path, options);
  }

  patch<T = any>(path: string, options: CallOptions = {}): Promise<T> {
    return this.call('PATCH', path, options);
  }

  delete<T = any>(path: string, options: CallOptions = {}): Promise<T> {
    return this.call('DELETE', path, options);
  }

  /** A file (a picture, a brand file). */
  async bytes(path: string, options: CallOptions = {}): Promise<Bytes> {
    const response = await this.fetch('GET', path, options);
    return {
      contentType: response.headers.get('content-type') ?? 'application/octet-stream',
      data: Buffer.from(await response.arrayBuffer()),
    };
  }

  async call<T>(method: string, path: string, options: CallOptions = {}): Promise<T> {
    const response = await this.fetch(method, path, options);
    const text = await response.text();
    if (!text) return undefined as T;
    return (isJson(response) ? JSON.parse(text) : text) as T;
  }

  private async fetch(method: string, path: string, options: CallOptions): Promise<Response> {
    const url = this.baseUrl + path + queryString(options.query);
    // problem+json too: some resources of the services declare it alone (as the Quarkus clients accepted any JSON)
    const headers: Record<string, string> = { Accept: 'application/json, application/problem+json;q=0.9', ...options.headers, ...(this.signed ? caller : {}) };
    if (options.tenant) headers[TENANT_HEADER] = options.tenant;
    let body: string | Uint8Array | undefined;
    if (options.bytes) {
      headers['Content-Type'] = options.bytes.contentType;
      body = new Uint8Array(options.bytes.data);
    } else if (options.body !== undefined) {
      headers['Content-Type'] = 'application/json';
      body = JSON.stringify(options.body, withoutNulls);
    }
    let response: Response;
    try {
      response = await fetch(url, { method, headers, body, signal: AbortSignal.timeout(options.timeout ?? this.timeout) });
    } catch (cause) {
      throw new ServiceUnavailable(this.name, cause);
    }
    if (!response.ok) {
      let answer: unknown;
      try {
        const text = await response.text();
        answer = text && isJson(response) ? JSON.parse(text) : text;
      } catch {
        answer = undefined;
      }
      throw new ServiceError(this.name, response.status, answer);
    }
    return response;
  }
}

function isJson(response: Response): boolean {
  const type = response.headers.get('content-type') ?? '';
  return type.includes('json');
}

/** {@code ?a=1&b=x&b=y}: lists repeated, absent values left out. */
export function queryString(query?: Query): string {
  if (!query) return '';
  const params = new URLSearchParams();
  for (const [key, value] of Object.entries(query)) {
    if (value === null || value === undefined) continue;
    if (Array.isArray(value)) value.forEach((v) => params.append(key, String(v)));
    else params.append(key, String(value));
  }
  const text = params.toString();
  return text ? `?${text}` : '';
}

/** A path segment, encoded. */
export function seg(value: string): string {
  return encodeURIComponent(value);
}
