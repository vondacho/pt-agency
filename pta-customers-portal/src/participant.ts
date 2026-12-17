import type { Request, Response } from 'express';
import { claim, metadataText, problem, REQUEST_HEADER, type SignIn, tenantOf, type User } from '@pta/portal-kit';

/** The claim of the account's metadata: its values base64url. */
export const METADATA_CLAIM = 'urn:zitadel:iam:user:metadata';
const UUID = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;

/** The account's metadata key naming its participant in the business. */
export function participantKey(business: string): string {
  return `customers.${business}`;
}

function toUuid(value: string | undefined): string | undefined {
  const v = value?.trim();
  return v && UUID.test(v) ? v.toLowerCase() : undefined;
}

/**
 * The signed-in participant. One account signs in to every business of the platform, and is a participant (a
 * pta-customer customer) of each business on its own: the account's metadata {@code customers.<business>} holds the
 * customer's id there, set by the platform (never by the account itself) and in the ID token.
 */
export class Participant {
  private constructor(
    private readonly req: Request,
    readonly user: User | undefined,
  ) {}

  static async of(req: Request, res: Response, signIn: SignIn): Promise<Participant> {
    return new Participant(req, await signIn.user(req, res));
  }

  get signedIn(): boolean {
    return this.user !== undefined;
  }

  /** The participant's id in the request's business, when the account is linked to one of its customers. */
  id(): string | undefined {
    if (!this.user) return undefined;
    const metadata = this.user.claims[METADATA_CLAIM] as Record<string, unknown> | undefined;
    return toUuid(metadataText(metadata?.[participantKey(tenantOf(this.req))]));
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
    const verified = this.user?.claims.email_verified;
    return verified === true || String(verified ?? '').toLowerCase() === 'true';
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
