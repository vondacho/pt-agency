/** The claim holding a person's businesses (Keycloak organizations) and their roles there. */
export const MEMBERSHIPS_CLAIM = 'organization';

/**
 * The roles a business gives; nobody has them but through a business: {@code owner} (its money and settings),
 * {@code staff} (its back office), {@code coach} (its coach workspace).
 */
export const BUSINESS_ROLES: ReadonlySet<string> = new Set(['owner', 'staff', 'coach']);

/**
 * The businesses a person works for and their roles in each, as the platform's identity provider tells them: Keycloak
 * organizations, one per business (alias = the business's slug), with groups named after the roles. The claim reads
 * e.g. {@code {"francois-marques": {"groups": ["/coach"]}}} or, without groups, the list of the businesses' slugs.
 */
export class Memberships {
  private constructor(private readonly byBusiness: ReadonlyMap<string, ReadonlySet<string>>) {}

  static none(): Memberships {
    return new Memberships(new Map());
  }

  /** From the claim's value (an object or an array); none when absent or not understood. */
  static of(claim: unknown): Memberships {
    const roles = new Map<string, ReadonlySet<string>>();
    if (Array.isArray(claim)) {
      claim.forEach((business) => roles.set(String(business), new Set()));
    } else if (claim && typeof claim === 'object') {
      for (const [business, value] of Object.entries(claim)) roles.set(business, groups(value));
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

/** "/coach" → coach; a sub-group's last name; only the business roles. */
function groups(value: unknown): ReadonlySet<string> {
  const list = (value as { groups?: unknown } | null)?.groups;
  const names = new Set<string>();
  if (Array.isArray(list)) {
    for (const group of list) {
      const path = String(group);
      const role = path.substring(path.lastIndexOf('/') + 1);
      if (BUSINESS_ROLES.has(role)) names.add(role);
    }
  }
  return names;
}

/**
 * A signed-in person's roles in a business: those the identity provider grants otherwise (the realm's), minus the
 * business roles, plus their roles in that business; an owner runs the business, its back office too.
 */
export function businessRoles(realmRoles: Iterable<string>, membershipsClaim: unknown, business: string | undefined): Set<string> {
  const roles = new Set([...realmRoles].filter((r) => !BUSINESS_ROLES.has(r)));
  if (business) {
    Memberships.of(membershipsClaim).roles(business).forEach((r) => roles.add(r));
    if (roles.has('owner')) roles.add('staff');
  }
  return roles;
}
