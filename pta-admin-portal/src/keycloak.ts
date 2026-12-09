import { seg, Service, ServiceError, withoutNulls } from '@pta/portal-kit';

export interface Domain {
  name: string;
}

/** A business's sign-in: its organization (alias = its slug); its attributes are what its sign-in pages draw it with. */
export interface Organization {
  id?: string | null;
  name?: string;
  alias?: string;
  enabled?: boolean;
  description?: string;
  domains?: Domain[] | null;
  attributes?: Record<string, string[]> | null;
}

export interface Group {
  id?: string;
  name: string;
}

export interface KeycloakUser {
  id?: string;
  username?: string;
  email?: string | null;
  firstName?: string | null;
  lastName?: string | null;
  enabled?: boolean;
  emailVerified?: boolean | null;
  requiredActions?: string[] | null;
}

/**
 * Keycloak's admin API, as far as the console needs it: the businesses' organizations, their groups (the roles a
 * business gives) and members, and the accounts. The console acts as its own client, whose service account has the
 * realm-management roles view-users, manage-users and manage-realm.
 */
export class KeycloakAdmin {
  readonly realm: string;
  private readonly keycloak: Service;

  constructor(
    realmUrl: string,
    private readonly clientId: string,
    private readonly clientSecret: string,
  ) {
    const url = realmUrl.replace(/\/+$/, '');
    const at = url.lastIndexOf('/realms/');
    if (at < 0) throw new Error(`Not a realm URL: ${realmUrl}`);
    this.realm = url.substring(at + '/realms/'.length);
    this.keycloak = new Service('keycloak', url.substring(0, at), 10_000);
  }

  /** A session of calls with a fresh token of the service account. */
  async session(): Promise<AdminApi> {
    const response = await fetch(`${this.keycloak.baseUrl}/realms/${seg(this.realm)}/protocol/openid-connect/token`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/x-www-form-urlencoded', Accept: 'application/json' },
      body: new URLSearchParams({ grant_type: 'client_credentials', client_id: this.clientId, client_secret: this.clientSecret }),
      signal: AbortSignal.timeout(10_000),
    });
    if (!response.ok) throw new Error(`Keycloak refused the service account's token (${response.status})`);
    const token = ((await response.json()) as { access_token: string }).access_token;
    return new AdminApi(this.keycloak, `/admin/realms/${seg(this.realm)}`, { Authorization: `Bearer ${token}` });
  }
}

export class AdminApi {
  constructor(
    private readonly keycloak: Service,
    private readonly base: string,
    private readonly headers: Record<string, string>,
  ) {}

  organizations(): Promise<Organization[]> {
    return this.get('/organizations', { first: 0, max: 1000, briefRepresentation: false });
  }

  /** The new organization's id. */
  async createOrganization(organization: Organization): Promise<string> {
    return this.created('/organizations', organization);
  }

  updateOrganization(id: string, organization: Organization): Promise<void> {
    return this.keycloak.put(`${this.base}/organizations/${seg(id)}`, { body: organization, headers: this.headers });
  }

  groups(organization: string): Promise<Group[]> {
    return this.get(`/organizations/${seg(organization)}/groups`);
  }

  createGroup(organization: string, group: Group): Promise<void> {
    return this.keycloak.post(`${this.base}/organizations/${seg(organization)}/groups`, { body: group, headers: this.headers });
  }

  groupMembers(organization: string, group: string): Promise<KeycloakUser[]> {
    return this.get(`/organizations/${seg(organization)}/groups/${seg(group)}/members`, { max: 1000 });
  }

  joinGroup(organization: string, group: string, user: string): Promise<void> {
    return this.keycloak.put(`${this.base}/organizations/${seg(organization)}/groups/${seg(group)}/members/${seg(user)}`,
      { headers: this.headers });
  }

  leaveGroup(organization: string, group: string, user: string): Promise<void> {
    return this.keycloak.delete(`${this.base}/organizations/${seg(organization)}/groups/${seg(group)}/members/${seg(user)}`,
      { headers: this.headers });
  }

  members(organization: string): Promise<KeycloakUser[]> {
    return this.get(`/organizations/${seg(organization)}/members`, { max: 1000 });
  }

  /** Keycloak reads the user's id as the body itself. */
  addMember(organization: string, user: string): Promise<void> {
    return this.keycloak.post(`${this.base}/organizations/${seg(organization)}/members`, {
      bytes: { contentType: 'application/json', data: Buffer.from(user) },
      headers: this.headers,
    });
  }

  removeMember(organization: string, user: string): Promise<void> {
    return this.keycloak.delete(`${this.base}/organizations/${seg(organization)}/members/${seg(user)}`, { headers: this.headers });
  }

  usersByEmail(email: string): Promise<KeycloakUser[]> {
    return this.get('/users', { email, exact: true });
  }

  /** The new account's id. */
  createUser(user: KeycloakUser): Promise<string> {
    return this.created('/users', user);
  }

  actionsEmail(user: string, actions: string[]): Promise<void> {
    return this.keycloak.put(`${this.base}/users/${seg(user)}/execute-actions-email`, { body: actions, headers: this.headers });
  }

  private get<T>(path: string, query?: Record<string, string | number | boolean>): Promise<T> {
    return this.keycloak.get(this.base + path, { query, headers: this.headers });
  }

  /** Creates, and reads the id at the end of the created resource's Location. */
  private async created(path: string, body: unknown): Promise<string> {
    const response = await fetch(this.keycloak.baseUrl + this.base + path, {
      method: 'POST',
      headers: { ...this.headers, 'Content-Type': 'application/json' },
      body: JSON.stringify(body, withoutNulls),
      signal: AbortSignal.timeout(10_000),
    });
    if (!response.ok) {
      throw new ServiceError('keycloak', response.status, await response.text().catch(() => ''));
    }
    const location = response.headers.get('location');
    if (!location) throw new Error(`Keycloak gave no location (${response.status})`);
    const created = new URL(location).pathname;
    return created.substring(created.lastIndexOf('/') + 1);
  }
}
