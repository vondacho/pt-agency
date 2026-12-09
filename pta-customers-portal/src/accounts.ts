import { seg, Service, ServiceError } from '@pta/portal-kit';
import { CUSTOMER_ID, CUSTOMERS } from './participant.ts';

export interface Account {
  id: string;
  username?: string;
}

/**
 * The accounts at the identity provider (Keycloak's admin API), as far as the site needs them: linking an account to
 * its participant in a business (a {@code customers} value {@code business/customer id}, which only an administrator
 * may set). The site acts as the client {@code pta-registration}, whose service account may view and manage users.
 */
export class KeycloakAccounts {
  private readonly keycloak: Service;
  private readonly realm: string;

  constructor(
    realmUrl: string,
    private readonly clientId: string,
    private readonly clientSecret: string,
    private readonly legacy: string | undefined,
  ) {
    const url = realmUrl.replace(/\/+$/, '');
    const at = url.lastIndexOf('/realms/');
    if (at < 0) throw new Error(`Not a realm URL: ${realmUrl}`);
    this.realm = url.substring(at + '/realms/'.length);
    this.keycloak = new Service('keycloak', url.substring(0, at), 7000);
  }

  private async authorization(): Promise<Record<string, string>> {
    const response = await fetch(`${this.keycloak.baseUrl}/realms/${seg(this.realm)}/protocol/openid-connect/token`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/x-www-form-urlencoded', Accept: 'application/json' },
      body: new URLSearchParams({ grant_type: 'client_credentials', client_id: this.clientId, client_secret: this.clientSecret }),
      signal: AbortSignal.timeout(7000),
    });
    const text = await response.text();
    if (!response.ok) throw new ServiceError('keycloak', response.status, text);
    return { Authorization: `Bearer ${(JSON.parse(text) as { access_token: string }).access_token}` };
  }

  private search(headers: Record<string, string>, q: string): Promise<Account[]> {
    return this.keycloak.get(`/admin/realms/${seg(this.realm)}/users`, { headers, query: { q, exact: true } });
  }

  /** The accounts already linked to that participant of the business. */
  async linkedTo(business: string, customer: string): Promise<Account[]> {
    const headers = await this.authorization();
    const linked = await this.search(headers, `${CUSTOMERS}:${business}/${customer}`);
    if (linked.length > 0 || this.legacy?.trim() !== business) return linked;
    return this.search(headers, `${CUSTOMER_ID}:${customer}`);
  }

  /**
   * Links the account to the participant of the business: a {@code customers} value, replacing the one of that
   * business; the other businesses' and the other attributes kept.
   */
  async link(business: string, account: string, customer: string): Promise<void> {
    const headers = await this.authorization();
    const path = `/admin/realms/${seg(this.realm)}/users/${seg(account)}`;
    const user = await this.keycloak.get<Record<string, any>>(path, { headers });
    const attributes = user.attributes && typeof user.attributes === 'object' && !Array.isArray(user.attributes)
      ? user.attributes : (user.attributes = {});
    const prefix = `${business}/`;
    const kept = Array.isArray(attributes[CUSTOMERS]) ? attributes[CUSTOMERS].map(String).filter((v: string) => !v.startsWith(prefix)) : [];
    attributes[CUSTOMERS] = [...kept, prefix + customer];
    await this.keycloak.put(path, { headers, body: user });
  }
}
