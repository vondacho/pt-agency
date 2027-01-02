import { isStatus } from './problems.ts';
import { seg } from './services.ts';
import { metadataText, metadataValue, type ZitadelApi } from './zitadel.ts';

/** A person's grant in the platform's project: their roles there, e.g. fabien-gerard:staff, operator. */
export interface Grant {
  id: string;
  userId: string;
  roleKeys?: string[];
}

/** An account, as Zitadel's v2 API gives it. */
export interface ZitadelUser {
  userId: string;
  username?: string;
  /** USER_STATE_INITIAL: invited, has not chosen a password yet */
  state?: string;
  human?: {
    profile?: { givenName?: string; familyName?: string; preferredLanguage?: string };
    email?: { email?: string; isVerified?: boolean };
  };
}

/**
 * Whether the person works for this business alone, and does not own it: only then may its owner do something to their
 * account, which would open the door of another business, or of the platform, with it.
 */
export function worksOnlyFor(business: string, grant: Grant | undefined): boolean {
  return (grant?.roleKeys ?? []).every((key) => key === `${business}:staff` || key === `${business}:coach`);
}

/** Whether the account's e-mail address was never confirmed: invited, not signed in yet. */
export function isPending(user: ZitadelUser | undefined): boolean {
  // Zitadel leaves isVerified out when false
  return user?.state === 'USER_STATE_INITIAL' || (user?.human !== undefined && user.human.email?.isVerified !== true);
}

/** The account's metadata key naming its participant in the business, a pta-customer customer. */
export function participantKey(business: string): string {
  return `customers.${business}`;
}

/** The accounts linked to this participant of the business. */
export async function accountsLinkedTo(api: ZitadelApi, business: string, customer: string): Promise<ZitadelUser[]> {
  const found = await api.post<{ result?: ZitadelUser[] }>('/v2/users', {
    queries: [{
      andQuery: {
        queries: [
          { metadataKeyFilter: { key: participantKey(business), method: 'TEXT_FILTER_METHOD_EQUALS' } },
          { metadataValueFilter: { value: metadataValue(customer), method: 'BYTE_FILTER_METHOD_EQUALS' } },
        ],
      },
    }],
  });
  return found.result ?? [];
}

/** The name a business gave the person when it added them: theirs alone to see, whatever the account's name is. */
const nameKey = (business: string) => `team.${business}`;

/**
 * The people working for the platform's businesses, at Zitadel: their accounts, their roles in the platform's project
 * and their invitations. Who calls decides which business's roles it may touch. For a machine user which is an
 * ORG_USER_MANAGER at least.
 */
export class ZitadelPeople {
  constructor(
    protected readonly api: ZitadelApi,
    readonly projectId: string,
  ) {}

  /** Every grant in the project (one per person, with all their roles). */
  async grants(): Promise<Grant[]> {
    const found = await this.api.post('/management/v1/users/grants/_search', {
      query: { limit: 1000 },
      queries: [{ projectIdQuery: { projectId: this.projectId } }],
    });
    return found.result ?? [];
  }

  async grantOf(userId: string): Promise<Grant | undefined> {
    const found = await this.api.post('/management/v1/users/grants/_search', {
      queries: [{ projectIdQuery: { projectId: this.projectId } }, { userIdQuery: { userId } }],
    });
    return found.result?.[0];
  }

  /** The person's roles in the project: their grant made, changed or (no role left) removed. */
  async grant(userId: string, existing: Grant | undefined, roleKeys: string[]): Promise<void> {
    const user = `/management/v1/users/${seg(userId)}/grants`;
    if (!existing) {
      if (roleKeys.length > 0) await this.api.post(user, { projectId: this.projectId, roleKeys });
    } else if (roleKeys.length === 0) {
      await this.api.delete(`${user}/${seg(existing.id)}`);
    } else {
      await this.api.put(`${user}/${seg(existing.id)}`, { roleKeys });
    }
  }

  async users(ids: string[]): Promise<ZitadelUser[]> {
    if (ids.length === 0) return [];
    const found = await this.api.post('/v2/users', { query: { limit: 1000 }, queries: [{ inUserIdsQuery: { userIds: ids } }] });
    return found.result ?? [];
  }

  async userByEmail(email: string): Promise<ZitadelUser | undefined> {
    const found = await this.api.post('/v2/users', {
      queries: [{ emailQuery: { emailAddress: email, method: 'TEXT_QUERY_METHOD_EQUALS_IGNORE_CASE' } }],
    });
    return found.result?.[0];
  }

  /** A new account (its e-mail address its user name), without a password: the new account's id. */
  async createUser(email: string, givenName: string, familyName: string, language?: string): Promise<string> {
    const made = await this.api.post('/v2/users/human', {
      username: email,
      // the language Zitadel writes to them in; none: the platform's
      profile: { givenName, familyName, ...(language ? { preferredLanguage: language } : {}) },
      // no e-mail of its own: the invitation checks the address too
      email: { email, returnCode: {} },
    });
    return made.userId;
  }

  /** Whether the account can sign in by itself already (it has a password): it then takes no invitation. */
  async hasPassword(userId: string): Promise<boolean> {
    const found = await this.api.get(`/v2/users/${seg(userId)}/authentication_methods`);
    return (found.authMethodTypes ?? []).length > 0;
  }

  /**
   * Sends the account an invitation, in place of an earlier one: a link to the sign-in pages (Login V2) to check its
   * e-mail address and choose a password, then to the portal of the business they are invited to. Without the template, Zitadel's link would open its old login.
   */
  async invite(userId: string, business: string, portal: 'BACKOFFICE' | 'WORKSPACE'): Promise<void> {
    const urlTemplate = `${this.api.url.replace(/\/+$/, '')}/ui/v2/login/verify?code={{.Code}}&userId={{.UserID}}`
      + `&organization={{.OrgID}}&invite=true&business=${seg(business)}&portal=${portal}`;
    await this.api.post(`/v2/users/${seg(userId)}/invite_code`, { sendCode: { applicationName: 'Operhythm', urlTemplate } });
  }

  /**
   * Takes away all their second factors, whoever lost their phone, and lets them in again when wrong codes locked them
   * out: their password is enough until they set up another. Doing it again finishes what stopped halfway.
   *
   * @return whether there was anything to do
   */
  async removeSecondFactors(userId: string): Promise<boolean> {
    const account = `/v2/users/${seg(userId)}`;
    const found = await this.api.post(`${account}/authentication_factors/_search`);
    const factors: { otp?: object; u2f?: { id: string } }[] = found.result ?? [];
    for (const { otp, u2f } of factors) {
      if (otp) await this.api.delete(`${account}/totp`);
      else if (u2f) await this.api.delete(`${account}/u2f/${seg(u2f.id)}`);
    }
    const [user] = await this.users([userId]);
    const locked = user?.state === 'USER_STATE_LOCKED';
    if (locked) await this.api.post(`${account}/unlock`);
    return locked || factors.some(({ otp, u2f }) => otp || u2f);
  }

  /** The accounts of this client of the business: the one they sign in with; none when they never made one. */
  async accountsOf(business: string, customer: string): Promise<string[]> {
    return (await accountsLinkedTo(this.api, business, customer)).map((user) => user.userId);
  }

  /** The name the business gave the person; none: it gave none. */
  async nameIn(business: string, userId: string): Promise<string | undefined> {
    try {
      return metadataText((await this.api.get(this.name(business, userId))).metadata?.value);
    } catch (failure) {
      if (isStatus(failure, 404)) return undefined;
      throw failure;
    }
  }

  async call(business: string, userId: string, name: string): Promise<void> {
    await this.api.post(this.name(business, userId), { value: metadataValue(name) });
  }

  async forgetName(business: string, userId: string): Promise<void> {
    await this.api.delete(this.name(business, userId)).catch((failure) => {
      if (!isStatus(failure, 404)) throw failure;
    });
  }

  private name(business: string, userId: string): string {
    return `/management/v1/users/${seg(userId)}/metadata/${seg(nameKey(business))}`;
  }
}
