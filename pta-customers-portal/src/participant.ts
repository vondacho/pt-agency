import type { Request, Response } from 'express';
import { claim, problem, REQUEST_HEADER, type SignIn, tenantOf, type User } from '@pta/portal-kit';

export const CUSTOMERS = 'customers';
export const CUSTOMER_ID = 'customer_id';
const UUID = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;

/** A claim's values: a JSON array, or a single one. */
function values(value: unknown): string[] {
  if (value == null) return [];
  if (Array.isArray(value)) return value.map((v) => String(v).trim());
  return [String(value).replaceAll('"', '').trim()];
}

function toUuid(value: string | undefined): string | undefined {
  const v = value?.replaceAll('"', '').trim();
  return v && UUID.test(v) ? v.toLowerCase() : undefined;
}

/**
 * The signed-in participant. One account signs in to every business of the platform, and is a participant (a
 * pta-customer customer) of each business on its own: the {@code customers} claim of their token lists them as
 * {@code business/customer id}, set by the identity provider; it never comes from the request itself. An account linked
 * before the platform has its customer of the legacy business in the {@code customer_id} claim.
 */
export class Participant {
  private constructor(
    private readonly req: Request,
    readonly user: User | undefined,
    private readonly legacy: string | undefined,
  ) {}

  static async of(req: Request, res: Response, signIn: SignIn, legacy: string | undefined): Promise<Participant> {
    return new Participant(req, await signIn.user(req, res), legacy?.trim() || undefined);
  }

  get signedIn(): boolean {
    return this.user !== undefined;
  }

  /** The participant's id in the request's business, when the account is linked to one of its customers. */
  id(): string | undefined {
    if (!this.user) return undefined;
    const business = tenantOf(this.req);
    const prefix = `${business}/`;
    const linked = toUuid(values(this.user.claims[CUSTOMERS]).find((v) => v.startsWith(prefix))?.substring(prefix.length));
    if (linked || this.legacy !== business) return linked;
    return toUuid(claim(this.user, CUSTOMER_ID));
  }

  /** The participant's id: 401 when anonymous, 403 when the account is not linked to a participant. */
  requireLinked(): string {
    if (!this.user) throw problem(401, 'Please sign in.');
    const id = this.id();
    if (!id) throw problem(403, 'Your account is not linked to a participant yet. Please contact the agency.');
    return id;
  }

  /**
   * {@link requireLinked} for a state-changing request, which must come from the SPA: a cross-site page cannot send a
   * custom header without a CORS preflight, which the site never grants.
   */
  requireLinkedFromSpa(): string {
    const id = this.requireLinked();
    requireSpa(this.req);
    return id;
  }

  /** The account's id at the identity provider (the token's subject). */
  accountId(): string | undefined {
    return this.user?.sub;
  }

  email(): string | undefined {
    return claim(this.user, 'email');
  }

  /** Whether the identity provider checked the account's e-mail address. */
  emailVerified(): boolean {
    return String(this.user?.claims.email_verified ?? '').toLowerCase() === 'true';
  }

  /** First and last name, as the identity provider has them. */
  names(): [string, string] | undefined {
    const given = this.user?.claims.given_name;
    const family = this.user?.claims.family_name;
    return given == null || family == null ? undefined : [String(given), String(family)];
  }

  /** First name, or the user name when the token has none. */
  displayName(): string | undefined {
    if (!this.user) return undefined;
    const given = this.user.claims.given_name;
    if (given != null) return String(given);
    const preferred = this.user.claims.preferred_username;
    return preferred != null ? String(preferred) : this.user.sub;
  }
}

/** 403 unless the request comes from the SPA (its header). */
export function requireSpa(req: Request): void {
  if (req.get(REQUEST_HEADER) !== '1') throw problem(403, `Missing ${REQUEST_HEADER} header.`);
}
