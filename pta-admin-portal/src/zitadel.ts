import { seg, ZitadelPeople } from '@pta/portal-kit';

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
export class ZitadelAdmin extends ZitadelPeople {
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
}
