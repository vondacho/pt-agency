import { seg, ZitadelApi } from '@pta/portal-kit';

/** A person's grant in the platform's project: their roles there, e.g. francois-marques:staff, operator. */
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
    profile?: { givenName?: string; familyName?: string };
    email?: { email?: string; isVerified?: boolean };
  };
}

/** What an OIDC app's configuration takes (and gives back, with more). */
const OIDC_SETTINGS = [
  'redirectUris', 'responseTypes', 'grantTypes', 'appType', 'authMethodType', 'postLogoutRedirectUris', 'devMode',
  'accessTokenType', 'accessTokenRoleAssertion', 'idTokenRoleAssertion', 'idTokenUserinfoAssertion', 'clockSkew',
  'additionalOrigins', 'skipNativeAppSuccessPage', 'backChannelLogoutUri', 'loginVersion',
] as const;

export interface OidcConfig {
  redirectUris?: string[];
  postLogoutRedirectUris?: string[];
  [setting: string]: unknown;
}

export interface App {
  id: string;
  name: string;
  oidcConfig?: OidcConfig;
}

/**
 * Zitadel's API, as far as the console needs it, in the platform's project: its roles (a business's are
 * {@code <slug>:<role>}), its portals' apps (the hosts they come back to), the people's grants and the accounts. The
 * console acts as the machine user {@code pta-console-sa}, an ORG_OWNER of the platform's organization.
 */
export class ZitadelAdmin {
  constructor(
    private readonly api: ZitadelApi,
    readonly projectId: string,
  ) {}

  private get project(): string {
    return `/management/v1/projects/${seg(this.projectId)}`;
  }

  /** The project's role keys. */
  async roles(): Promise<string[]> {
    const found = await this.api.post(`${this.project}/roles/_search`, { query: { limit: 1000 } });
    return (found.result ?? []).map((r: { key: string }) => r.key);
  }

  async addRoles(keys: string[], group: string): Promise<void> {
    await this.api.post(`${this.project}/roles/_bulk`, { roles: keys.map((key) => ({ key, displayName: key, group })) });
  }

  async apps(): Promise<App[]> {
    const found = await this.api.post(`${this.project}/apps/_search`, { query: { limit: 100 } });
    return found.result ?? [];
  }

  /** Changes the app's OIDC settings: those given, the others as they are. */
  async updateApp(app: App, changes: OidcConfig): Promise<void> {
    const merged: Record<string, unknown> = { ...app.oidcConfig, ...changes };
    const body = Object.fromEntries(OIDC_SETTINGS.filter((k) => merged[k] !== undefined).map((k) => [k, merged[k]]));
    await this.api.put(`${this.project}/apps/${seg(app.id)}/oidc_config`, body);
  }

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
  async createUser(email: string, givenName: string, familyName: string): Promise<string> {
    const made = await this.api.post('/v2/users/human', {
      username: email,
      profile: { givenName, familyName },
      // no e-mail of its own: the invitation checks the address too
      email: { email, returnCode: {} },
    });
    return made.userId;
  }

  /**
   * Sends the account an invitation: a link to the sign-in pages (Login V2) to check its e-mail address and choose a
   * password. Without the template, Zitadel's link would open its old login.
   */
  async invite(userId: string): Promise<void> {
    const urlTemplate = `${this.api.url.replace(/\/+$/, '')}/ui/v2/login/verify?code={{.Code}}&userId={{.UserID}}`
      + '&organization={{.OrgID}}&invite=true';
    await this.api.post(`/v2/users/${seg(userId)}/invite_code`, { sendCode: { applicationName: 'PT Agency', urlTemplate } });
  }
}
