import { ServiceError } from './problems.ts';
import { type CallOptions, Service } from './services.ts';

/** What a machine user asks for: an access token Zitadel's own API takes. */
const API_SCOPE = 'openid urn:zitadel:iam:org:project:id:zitadel:aud';

/**
 * Zitadel's API as a machine user of the platform's organization (client credentials): its token is fetched when
 * needed and kept until shortly before it expires. Its rights are its organization roles (e.g. ORG_USER_MANAGER).
 */
export class ZitadelApi {
  private readonly zitadel: Service;
  private token?: { value: string; until: number };

  constructor(
    /** the identity provider's URL (the issuer), e.g. http://localhost:8180 */
    readonly url: string,
    private readonly clientId: string,
    private readonly clientSecret: string,
    timeout = 10_000,
  ) {
    this.zitadel = new Service('zitadel', url.replace(/\/+$/, ''), timeout, false);
  }

  get<T = any>(path: string, options: CallOptions = {}): Promise<T> {
    return this.call('GET', path, options);
  }

  post<T = any>(path: string, body: unknown = {}): Promise<T> {
    return this.call('POST', path, { body });
  }

  put<T = any>(path: string, body: unknown = {}): Promise<T> {
    return this.call('PUT', path, { body });
  }

  delete<T = any>(path: string): Promise<T> {
    return this.call('DELETE', path);
  }

  private async call<T>(method: string, path: string, options: CallOptions = {}): Promise<T> {
    const headers = { ...options.headers, Authorization: `Bearer ${await this.accessToken()}` };
    return this.zitadel.call<T>(method, path, { ...options, headers });
  }

  private async accessToken(): Promise<string> {
    if (this.token && this.token.until > Date.now()) return this.token.value;
    const response = await fetch(`${this.zitadel.baseUrl}/oauth/v2/token`, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/x-www-form-urlencoded',
        Accept: 'application/json',
        Authorization: `Basic ${Buffer.from(`${encodeURIComponent(this.clientId)}:${encodeURIComponent(this.clientSecret)}`).toString('base64')}`,
      },
      body: new URLSearchParams({ grant_type: 'client_credentials', scope: API_SCOPE }),
      signal: AbortSignal.timeout(10_000),
    });
    const text = await response.text();
    if (!response.ok) throw new ServiceError('zitadel', response.status, text);
    const answer = JSON.parse(text) as { access_token: string; expires_in?: number };
    this.token = { value: answer.access_token, until: Date.now() + Math.max(0, (answer.expires_in ?? 300) - 60) * 1000 };
    return this.token.value;
  }
}

/** A metadata value as Zitadel's API takes it (base64). */
export function metadataValue(text: string): string {
  return Buffer.from(text, 'utf8').toString('base64');
}

/** A metadata value as Zitadel gives it (base64, in a token base64url), as text; undefined when none. */
export function metadataText(value: unknown): string | undefined {
  if (typeof value !== 'string' || !value) return undefined;
  return Buffer.from(value.replaceAll('-', '+').replaceAll('_', '/'), 'base64').toString('utf8');
}
