import { isStatus, log, problem, relayDetail, seg, Service } from '@pta/portal-kit';
import type { AdminApi, KeycloakAdmin, Organization } from './keycloak.ts';

/** The roles a business gives, as its organization's groups. */
export const ROLES = ['owner', 'staff', 'coach'];
/** The languages the portals speak. */
export const LANGUAGES = ['fr', 'en', 'de', 'es', 'pt'];
const EMAIL = /^[^@\s]+@[^@\s]+\.[^@\s]+$/;
/** A brand file's name, as pta-tenant takes it: its portals serve it at /brand/{name}. */
export const FILE = /^[a-z0-9][a-z0-9_-]*\.(svg|png|jpg|webp|ico|css|json)$/;
/** The largest brand file pta-tenant takes. */
export const MAX_FILE = 10 * 1024 * 1024;
const FILE_TYPES: Record<string, string> = {
  svg: 'image/svg+xml', png: 'image/png', jpg: 'image/jpeg', webp: 'image/webp', ico: 'image/x-icon',
  css: 'text/css; charset=utf-8', json: 'application/json',
};
const TENANT_UNAVAILABLE = 'The registry of businesses is temporarily unavailable.';
const SIGN_IN_UNAVAILABLE = 'The sign-in service is temporarily unavailable.';

/** A file of a business's brand (logo, banners, favicon, theme.css, messages.json); a picture's size when known. */
export interface BrandFile {
  name: string;
  contentType: string;
  size: number;
  width?: number | null;
  height?: number | null;
}

export interface Host {
  host: string;
  portal: string;
}

/** A business in the list: whether its sign-in (organization) exists, the languages its portals speak. */
export interface Summary {
  id: string;
  name: string;
  status: string;
  currency: string | null;
  offerings: string[];
  hosts: Host[];
  signIn: boolean;
  languages: string[];
  defaultLanguage: string | null;
}

/** Someone working for the business, with their roles in it; pending: has not confirmed their e-mail yet (invited). */
export interface Person {
  id?: string;
  email?: string | null;
  firstName?: string | null;
  lastName?: string | null;
  roles: string[];
  pending: boolean;
}

/** What the operator sets; the rest of the registration (the brand's words and pictures) is kept. */
export interface Input {
  name?: string;
  status?: string;
  currency?: string;
  offerings?: string[];
  hosts?: { host?: string; portal?: string }[];
  languages?: string[];
  defaultLanguage?: string;
}

/** @param roles the person's roles in the business; none: they no longer work for it */
export interface PersonInput {
  email?: string;
  firstName?: string;
  lastName?: string;
  roles?: string[];
}

type Json = Record<string, any>;

/**
 * The platform's businesses, as its operator runs them: each registered in pta-tenant (name, currency, status, offer,
 * the hosts of its portals) and with its sign-in in Keycloak: an organization whose alias is its slug and whose groups
 * are the roles it gives, its people its members.
 */
export class Businesses {
  constructor(
    private readonly tenants: Service,
    private readonly keycloak: KeycloakAdmin,
    /** the address of a business's customer site, {@code {host}} replaced */
    private readonly customerSite: string,
  ) {}

  async all(): Promise<Summary[]> {
    const list = await this.tenants.get<Json[]>('/tenants').catch((f) => { throw relayDetail(f, TENANT_UNAVAILABLE); });
    const orgs = await this.organizations();
    return list.map((t) => summary(t, orgs.has(String(t.id))))
      .sort((a, b) => compare(a.name.toLowerCase(), b.name.toLowerCase()));
  }

  async one(id: string): Promise<Summary & { people: Person[] }> {
    const tenant = await this.tenants.get<Json>(`/tenants/${seg(id)}`).catch((f) => { throw relayDetail(f, TENANT_UNAVAILABLE); });
    const org = (await this.organizations()).get(id);
    const people = org ? await this.people(org) : [];
    return { ...summary(tenant, org !== undefined), people };
  }

  /**
   * Registers the business (or changes it) in pta-tenant, keeping what the console does not edit, then makes sure its
   * sign-in exists: its organization, named and with the domains of its hosts, and the groups of its roles.
   */
  async save(id: string, input: Input | undefined) {
    if (!input || typeof input.name !== 'string' || !input.name.trim()) throw problem(400, 'The business needs a name.');
    if (input.languages != null) {
      const unknown = input.languages.filter((l) => !LANGUAGES.includes(l));
      if (input.languages.length === 0 || unknown.length > 0) {
        throw problem(400, `The portals speak some of [${LANGUAGES.join(', ')}].`);
      }
      if (input.defaultLanguage != null && !input.languages.includes(input.defaultLanguage)) {
        throw problem(400, "The default language must be one of the business's.");
      }
    }
    let existing: Json;
    try {
      existing = await this.tenants.get<Json>(`/tenants/${seg(id)}`);
    } catch (failure) {
      if (!isStatus(failure, 404)) throw relayDetail(failure, TENANT_UNAVAILABLE);
      existing = { id };
    }
    const tenant: Json = structuredClone(existing);
    tenant.name = input.name.trim();
    if (input.status != null) tenant.status = input.status;
    if (input.currency != null) tenant.currency = input.currency.trim().toUpperCase();
    if (input.offerings != null) tenant.offerings = input.offerings;
    if (input.hosts != null) tenant.hosts = input.hosts.filter((h) => h.host != null && h.host.trim() !== '');
    if (input.languages != null) {
      const brand = tenant.brand && typeof tenant.brand === 'object' && !Array.isArray(tenant.brand) ? tenant.brand : (tenant.brand = {});
      brand.languages = input.languages;
      brand.defaultLanguage = input.defaultLanguage ?? input.languages[0];
    }
    const saved = await this.tenants.put<Json>(`/tenants/${seg(id)}`, { body: tenant })
      .catch((f) => { throw relayDetail(f, TENANT_UNAVAILABLE); });
    await this.signIn(id, String(saved.name ?? ''), hosts(saved), this.brandOf(saved));
    return this.one(id);
  }

  /** The files of the business's brand, by name. */
  async files(id: string): Promise<BrandFile[]> {
    const files = await this.tenants.get<BrandFile[]>(`/tenants/${seg(id)}/assets`)
      .catch((f) => { throw relayDetail(f, TENANT_UNAVAILABLE); });
    return files.sort((a, b) => compare(a.name, b.name));
  }

  /** A file of the business's brand, its bytes and type. */
  async file(id: string, name: string) {
    return this.tenants.bytes(`/tenants/${seg(id)}/assets/${seg(fileName(name))}`)
      .catch((f) => { throw relayDetail(f, TENANT_UNAVAILABLE); });
  }

  /** Adds or replaces a file of the business's brand; its type follows from its name. */
  async saveFile(id: string, name: string, data: Buffer | undefined): Promise<BrandFile> {
    const type = FILE_TYPES[fileName(name).split('.').pop()!];
    if (!data || !Buffer.isBuffer(data) || data.length === 0) throw problem(400, 'The file is empty.');
    if (data.length > MAX_FILE) throw problem(413, 'A brand file is 10 MB at most.');
    return this.tenants.put<BrandFile>(`/tenants/${seg(id)}/assets/${seg(name)}`, { bytes: { contentType: type, data } })
      .catch((f) => { throw relayDetail(f, TENANT_UNAVAILABLE); });
  }

  /** Removes a file of the business's brand. */
  async removeFile(id: string, name: string): Promise<void> {
    await this.tenants.delete(`/tenants/${seg(id)}/assets/${seg(fileName(name))}`)
      .catch((f) => { throw relayDetail(f, TENANT_UNAVAILABLE); });
  }

  /**
   * Gives the person the roles in the business (none: removes them from it). Someone the platform does not know gets
   * an account, and an e-mail to choose their password; who signs in already keeps their account.
   */
  async person(id: string, input: PersonInput | undefined) {
    if (!input || typeof input.email !== 'string' || !EMAIL.test(input.email.trim())) {
      throw problem(400, 'An e-mail address is required.');
    }
    const roles = input.roles ?? [];
    const unknown = roles.filter((r) => !ROLES.includes(r));
    if (unknown.length > 0) {
      throw problem(400, `Unknown roles [${unknown.join(', ')}]: a business gives [${ROLES.join(', ')}].`);
    }
    const email = input.email.trim().toLowerCase();
    const tenant = await this.tenants.get<Json>(`/tenants/${seg(id)}`).catch((f) => { throw relayDetail(f, TENANT_UNAVAILABLE); });
    const org = await this.signIn(id, String(tenant.name ?? ''), hosts(tenant), this.brandOf(tenant));
    try {
      const api = await this.keycloak.session();
      const found = await api.usersByEmail(email);
      const user = found.length > 0 ? found[0].id! : roles.length === 0 ? undefined : await invite(api, email, input);
      if (user) await assign(api, org, user, roles);
    } catch (failure) {
      throw relayDetail(failure, SIGN_IN_UNAVAILABLE);
    }
    return this.one(id);
  }

  /**
   * What its sign-in pages draw the business with, as its organization's attributes: the address of its customer site
   * (ptaSite: its logo, colours and the way back) and the languages of its site (ptaLanguages).
   */
  brandOf(tenant: Json): Record<string, string[]> {
    const attributes: Record<string, string[]> = {};
    const site = (tenant.hosts ?? []).find((h: Json) => h?.portal === 'WWW' && h?.host !== 'localhost');
    if (site) attributes.ptaSite = [this.customerSite.replace('{host}', String(site.host ?? ''))];
    const languages = (tenant.brand?.languages ?? []).map(String);
    if (languages.length > 0) attributes.ptaLanguages = languages;
    return attributes;
  }

  /** The business's organization, created or brought up to date, with the groups of its roles. */
  async signIn(id: string, name: string, domains: string[], attributes: Record<string, string[]>): Promise<Organization> {
    try {
      const api = await this.keycloak.session();
      const found = (await api.organizations()).find((o) => o.alias === id);
      const wanted: Organization = {
        id: found?.id ?? null, name, alias: id, enabled: true, description: `The business ${id}`,
        domains: domains.map((d) => ({ name: d })), attributes,
      };
      let org: Organization;
      if (!found) {
        org = { ...wanted, id: await api.createOrganization(wanted) };
        log.info(`organization ${org.id} created for business ${id}`);
      } else {
        const same = name === found.name
          && sameSet((found.domains ?? []).map((d) => d.name), domains)
          && canonical(attributes) === canonical(found.attributes ?? {});
        if (!same) await api.updateOrganization(found.id!, wanted);
        org = same ? found : wanted;
      }
      const groups = await api.groups(org.id!);
      for (const role of ROLES) {
        if (!groups.some((g) => g.name === role)) await api.createGroup(org.id!, { name: role });
      }
      return org;
    } catch (failure) {
      throw relayDetail(failure, SIGN_IN_UNAVAILABLE);
    }
  }

  private async people(org: Organization): Promise<Person[]> {
    try {
      const api = await this.keycloak.session();
      const members = await api.members(org.id!);
      const byRole: [string, Set<string>][] = [];
      for (const group of await api.groups(org.id!)) {
        if (!ROLES.includes(group.name)) continue;
        const users = await api.groupMembers(org.id!, group.id!);
        byRole.push([group.name, new Set(users.map((u) => u.id!))]);
      }
      return members.map((m) => ({
        id: m.id,
        email: m.email,
        firstName: m.firstName,
        lastName: m.lastName,
        roles: ROLES.filter((r) => byRole.some(([name, ids]) => name === r && ids.has(m.id!))),
        pending: m.emailVerified === false || (m.requiredActions != null && m.requiredActions.length > 0),
      })).sort((a, b) => compare(a.email ?? '', b.email ?? ''));
    } catch (failure) {
      throw relayDetail(failure, SIGN_IN_UNAVAILABLE);
    }
  }

  private async organizations(): Promise<Map<string, Organization>> {
    try {
      const api = await this.keycloak.session();
      const byAlias = new Map<string, Organization>();
      for (const org of await api.organizations()) if (org.alias && !byAlias.has(org.alias)) byAlias.set(org.alias, org);
      return byAlias;
    } catch (failure) {
      throw relayDetail(failure, SIGN_IN_UNAVAILABLE);
    }
  }
}

async function invite(api: AdminApi, email: string, input: PersonInput): Promise<string> {
  const actions = ['VERIFY_EMAIL', 'UPDATE_PASSWORD'];
  const created = await api.createUser({
    username: email, email, firstName: blankToNull(input.firstName), lastName: blankToNull(input.lastName),
    enabled: true, emailVerified: false, requiredActions: actions,
  });
  try {
    await api.actionsEmail(created, actions);
  } catch (failure) {
    log.warn(`no invitation e-mail to ${email}: ${String(failure)}`);
  }
  log.info(`account ${created} created for ${email}`);
  return created;
}

/** The person's groups follow the roles; no role: no longer a member. */
async function assign(api: AdminApi, org: Organization, user: string, roles: string[]): Promise<void> {
  if (roles.length === 0) {
    await api.removeMember(org.id!, user).catch((f) => { if (!isStatus(f, 404)) throw f; });
    return;
  }
  const members = await api.members(org.id!);
  if (!members.some((m) => m.id === user)) await api.addMember(org.id!, user);
  for (const group of await api.groups(org.id!)) {
    if (!ROLES.includes(group.name)) continue;
    if (roles.includes(group.name)) await api.joinGroup(org.id!, group.id!, user);
    else await api.leaveGroup(org.id!, group.id!, user).catch((f) => { if (!isStatus(f, 404)) throw f; });
  }
}

/** The business's hosts, as the domains of its organization (a host of another business is refused by pta-tenant). */
function hosts(tenant: Json): string[] {
  const found = new Set<string>();
  for (const h of tenant.hosts ?? []) {
    const host = String(h?.host ?? '');
    if (host.trim() && host !== 'localhost' && host.includes('.')) found.add(host);
  }
  return [...found];
}

function summary(t: Json, signIn: boolean): Summary {
  return {
    id: String(t.id),
    name: String(t.name ?? ''),
    status: t.status ?? 'ACTIVE',
    currency: t.currency ?? null,
    offerings: [...(t.offerings ?? [])].map(String).sort(),
    hosts: (t.hosts ?? []).map((h: Json) => ({ host: String(h.host ?? ''), portal: String(h.portal ?? '') })),
    signIn,
    languages: (t.brand?.languages ?? []).map(String),
    defaultLanguage: t.brand?.defaultLanguage ?? null,
  };
}

function sameSet(a: string[], b: string[]): boolean {
  const x = new Set(a);
  const y = new Set(b);
  return x.size === y.size && [...x].every((v) => y.has(v));
}

/** Attributes compared whatever their order. */
function fileName(name: string): string {
  if (!FILE.test(name)) {
    throw problem(400, 'A brand file is named in lower case, e.g. logo.svg, banner-1.jpg, favicon.png, theme.css, messages.json.');
  }
  return name;
}

function canonical(attributes: Record<string, string[]>): string {
  return JSON.stringify(Object.keys(attributes).sort().map((k) => [k, attributes[k]]));
}

function compare(a: string, b: string): number {
  return a < b ? -1 : a > b ? 1 : 0;
}

function blankToNull(value: string | undefined): string | null {
  return value == null || !value.trim() ? null : value.trim();
}
