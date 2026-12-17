/**
 * The claim holding a person's roles in the platform's project at Zitadel, as an object whose keys are the roles: a
 * business role is {@code <business slug>:<role>}, a platform role (e.g. {@code operator}) has no colon.
 */
export const MEMBERSHIPS_CLAIM = 'urn:zitadel:iam:org:project:roles';

/**
 * The roles a business gives; nobody has them but through a business: {@code owner} (its money and settings),
 * {@code staff} (its back office), {@code coach} (its coach workspace).
 */
export const BUSINESS_ROLES: ReadonlySet<string> = new Set(['owner', 'staff', 'coach']);

/** The role keys of the claim's value (an object keyed by role, or a list of them); none when not understood. */
export function roleKeys(claim: unknown): string[] {
  if (Array.isArray(claim)) return claim.map(String);
  if (claim && typeof claim === 'object') return Object.keys(claim);
  return [];
}

/** The platform's roles among the claim's (those of no business). */
export function platformRoles(claim: unknown): string[] {
  return roleKeys(claim).filter((key) => !key.includes(':'));
}

/**
 * The businesses a person works for and their roles in each, as the platform's identity provider tells them: the
 * project roles {@code <slug>:<role>} granted to them, e.g. {@code {"francois-marques:coach": {...}}}.
 */
export class Memberships {
  private constructor(private readonly byBusiness: ReadonlyMap<string, ReadonlySet<string>>) {}

  static none(): Memberships {
    return new Memberships(new Map());
  }

  /** From the claim's value; none when absent or not understood. Only the business roles count. */
  static of(claim: unknown): Memberships {
    const roles = new Map<string, Set<string>>();
    for (const key of roleKeys(claim)) {
      const at = key.lastIndexOf(':');
      if (at <= 0) continue;
      const business = key.substring(0, at);
      const role = key.substring(at + 1);
      if (!BUSINESS_ROLES.has(role)) continue;
      const granted = roles.get(business) ?? new Set<string>();
      granted.add(role);
      roles.set(business, granted);
    }
    return new Memberships(roles);
  }

  businesses(): string[] {
    return [...this.byBusiness.keys()];
  }

  member(business: string): boolean {
    return this.byBusiness.has(business);
  }

  /** The person's roles in the business; none when not a member. */
  roles(business: string): ReadonlySet<string> {
    return this.byBusiness.get(business) ?? new Set();
  }

  /** The businesses where the person has the role. */
  withRole(role: string): string[] {
    return [...this.byBusiness].filter(([, granted]) => granted.has(role)).map(([business]) => business);
  }
}

/**
 * A signed-in person's roles in a business: the platform's, minus the business roles, plus their roles in that
 * business; an owner runs the business, its back office too.
 */
export function businessRoles(platform: Iterable<string>, membershipsClaim: unknown, business: string | undefined): Set<string> {
  const roles = new Set([...platform].filter((r) => !BUSINESS_ROLES.has(r)));
  if (business) {
    Memberships.of(membershipsClaim).roles(business).forEach((r) => roles.add(r));
    if (roles.has('owner')) roles.add('staff');
  }
  return roles;
}
