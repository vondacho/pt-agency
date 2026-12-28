import { isStatus, log, problem, relayDetail, seg, Service } from '@pta/portal-kit';
import type { Grant, ZitadelAdmin } from './zitadel.ts';

/** The roles a business gives: the project roles {@code <slug>:<role>}. */
export const ROLES = ['owner', 'staff', 'coach'];
/** The portals a business has hosts of, by their app at Zitadel: each comes back to the business's hosts. */
export const APPS: Record<string, string> = { WWW: 'pta-www', BACKOFFICE: 'pta-backoffice', WORKSPACE: 'pta-workspace' };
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

/** A business in the list: whether its sign-in (its roles) exists, the languages its portals speak. */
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
 * the hosts of its portals) and with its sign-in in Zitadel: the project roles {@code <slug>:<role>} it gives, its
 * people those granted them, its hosts among those its portals' apps come back to.
 */
export class Businesses {
  constructor(
    private readonly tenants: Service,
    private readonly zitadel: ZitadelAdmin,
    /** the address a portal of the business is reached at, from its host */
    private readonly originOf: (host: string, portal: string) => string,
  ) {}

  async all(): Promise<Summary[]> {
    const list = await this.tenants.get<Json[]>('/tenants').catch((f) => { throw relayDetail(f, TENANT_UNAVAILABLE); });
    const roles = await this.roleKeys();
    return list.map((t) => summary(t, hasRoles(roles, String(t.id))))
      .sort((a, b) => compare(a.name.toLowerCase(), b.name.toLowerCase()));
  }

  async one(id: string): Promise<Summary & { people: Person[] }> {
    const tenant = await this.tenants.get<Json>(`/tenants/${seg(id)}`).catch((f) => { throw relayDetail(f, TENANT_UNAVAILABLE); });
    const roles = await this.roleKeys();
    const people = roles.some((r) => r.startsWith(`${id}:`)) ? await this.people(id) : [];
    return { ...summary(tenant, hasRoles(roles, id)), people };
  }

  /**
   * Registers the business (or changes it) in pta-tenant, keeping what the console does not edit, then makes sure its
   * sign-in exists: its roles, and its hosts among those its portals' apps come back to.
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
    const saved = await this.write(id, input).catch((f) => { throw relayDetail(f, TENANT_UNAVAILABLE); });
    await this.signIn(id, saved);
    return this.one(id);
  }

  /**
   * Writes what the operator sets on the business as it is registered now; made anew on it, twice at most, when it
   * changed since it was read (pta-tenant's 412): what its owner words meanwhile is kept.
   */
  private async write(id: string, input: Input, left = 2): Promise<Json> {
    let existing: Json;
    try {
      existing = await this.tenants.get<Json>(`/tenants/${seg(id)}`);
    } catch (failure) {
      if (!isStatus(failure, 404)) throw relayDetail(failure, TENANT_UNAVAILABLE);
      existing = { id };
    }
    const tenant: Json = structuredClone(existing);
    tenant.name = input.name!.trim();
    if (input.status != null) tenant.status = input.status;
    if (input.currency != null) tenant.currency = input.currency.trim().toUpperCase();
    if (input.offerings != null) tenant.offerings = input.offerings;
    if (input.hosts != null) tenant.hosts = input.hosts.filter((h) => h.host != null && h.host.trim() !== '');
    if (input.languages != null) {
      const brand = tenant.brand && typeof tenant.brand === 'object' && !Array.isArray(tenant.brand) ? tenant.brand : (tenant.brand = {});
      brand.languages = input.languages;
      brand.defaultLanguage = input.defaultLanguage ?? input.languages[0];
    }
    try {
      return await this.tenants.put<Json>(`/tenants/${seg(id)}`, { body: tenant });
    } catch (failure) {
      if (left === 0 || !isStatus(failure, 412)) throw failure;
      return this.write(id, input, left - 1);
    }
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
    await this.signIn(id, tenant);
    try {
      const found = await this.zitadel.userByEmail(email);
      const user = found ? found.userId : roles.length === 0 ? undefined : await invite(this.zitadel, email, input);
      if (user) {
        const grant = await this.zitadel.grantOf(user);
        const elsewhere = (grant?.roleKeys ?? []).filter((k) => !k.startsWith(`${id}:`));
        await this.zitadel.grant(user, grant, [...elsewhere, ...roles.map((r) => `${id}:${r}`)]);
      }
    } catch (failure) {
      throw relayDetail(failure, SIGN_IN_UNAVAILABLE);
    }
    return this.one(id);
  }

  /**
   * The business's sign-in, created or brought up to date: the roles it gives, and its hosts among those the apps of
   * its portals come back to (a host it no longer has stays there: pta-tenant gives a host to one business only).
   */
  async signIn(id: string, tenant: Json): Promise<void> {
    try {
      const existing = new Set(await this.zitadel.roles());
      const missing = ROLES.map((r) => `${id}:${r}`).filter((k) => !existing.has(k));
      if (missing.length > 0) {
        await this.zitadel.addRoles(missing, id);
        log.info(`roles ${missing.join(', ')} created for business ${id}`);
      }
      const apps = await this.zitadel.apps();
      for (const [portal, name] of Object.entries(APPS)) {
        const app = apps.find((a) => a.name === name);
        const origins = hostsOf(tenant, portal).map((h) => this.originOf(h, portal));
        if (!app || origins.length === 0) continue;
        const redirects = union(app.oidcConfig?.redirectUris, origins.map((o) => `${o}/login`));
        const logouts = union(app.oidcConfig?.postLogoutRedirectUris, origins.map((o) => `${o}/`));
        if (redirects.length === (app.oidcConfig?.redirectUris ?? []).length
          && logouts.length === (app.oidcConfig?.postLogoutRedirectUris ?? []).length) continue;
        await this.zitadel.updateApp(app, { redirectUris: redirects, postLogoutRedirectUris: logouts });
        log.info(`${name} comes back to ${origins.join(', ')} (business ${id})`);
      }
    } catch (failure) {
      throw relayDetail(failure, SIGN_IN_UNAVAILABLE);
    }
  }

  private async people(id: string): Promise<Person[]> {
    try {
      const prefix = `${id}:`;
      const grants = (await this.zitadel.grants())
        .map((g): [Grant, string[]] => [g, (g.roleKeys ?? []).filter((k) => k.startsWith(prefix)).map((k) => k.substring(prefix.length))])
        .filter(([, roles]) => roles.length > 0);
      const users = new Map((await this.zitadel.users(grants.map(([g]) => g.userId))).map((u) => [u.userId, u]));
      return grants.map(([g, roles]) => {
        const u = users.get(g.userId);
        return {
          id: g.userId,
          email: u?.human?.email?.email ?? u?.username ?? null,
          firstName: u?.human?.profile?.givenName ?? null,
          lastName: u?.human?.profile?.familyName ?? null,
          roles: ROLES.filter((r) => roles.includes(r)),
          // Zitadel leaves isVerified out when false
          pending: u?.state === 'USER_STATE_INITIAL' || (u?.human !== undefined && u.human.email?.isVerified !== true),
        };
      }).sort((a, b) => compare(a.email ?? '', b.email ?? ''));
    } catch (failure) {
      throw relayDetail(failure, SIGN_IN_UNAVAILABLE);
    }
  }

  private async roleKeys(): Promise<string[]> {
    try {
      return await this.zitadel.roles();
    } catch (failure) {
      throw relayDetail(failure, SIGN_IN_UNAVAILABLE);
    }
  }
}

/**
 * A new account for the e-mail address, and its invitation (to check the address and choose a password). Zitadel
 * needs both names: the address's local part stands for one not given.
 */
async function invite(zitadel: ZitadelAdmin, email: string, input: PersonInput): Promise<string> {
  const local = email.substring(0, email.indexOf('@'));
  const created = await zitadel.createUser(email, blankToNull(input.firstName) ?? local, blankToNull(input.lastName) ?? local);
  try {
    await zitadel.invite(created);
  } catch (failure) {
    log.warn(`no invitation e-mail to ${email}: ${String(failure)}`);
  }
  log.info(`account ${created} created for ${email}`);
  return created;
}

/** Whether the business's roles all exist. */
function hasRoles(roles: string[], id: string): boolean {
  return ROLES.every((r) => roles.includes(`${id}:${r}`));
}

/** The business's hosts of the portal. */
function hostsOf(tenant: Json, portal: string): string[] {
  const found = new Set<string>();
  for (const h of tenant.hosts ?? []) {
    const host = String(h?.host ?? '').trim();
    if (host && h?.portal === portal) found.add(host);
  }
  return [...found];
}

function union(have: string[] | undefined, want: string[]): string[] {
  return [...new Set([...(have ?? []), ...want])];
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


function fileName(name: string): string {
  if (!FILE.test(name)) {
    throw problem(400, 'A brand file is named in lower case, e.g. logo.svg, banner-1.jpg, favicon.png, theme.css, messages.json.');
  }
  return name;
}


function compare(a: string, b: string): number {
  return a < b ? -1 : a > b ? 1 : 0;
}

function blankToNull(value: string | undefined): string | null {
  return value == null || !value.trim() ? null : value.trim();
}
