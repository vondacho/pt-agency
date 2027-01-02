import { type Grant, isPending, isStatus, log, seg, Service, type ZitadelUser } from '@pta/portal-kit';
import { refused, relayed } from './refusals.ts';
import type { ZitadelAdmin } from './zitadel.ts';

/** The identity provider, as far as the console needs it: the businesses' roles, the portals' apps, the accounts. */
export type SignInService = Pick<ZitadelAdmin, 'roles' | 'addRoles' | 'apps' | 'updateApp' | 'grants' | 'grantOf' | 'grant' | 'users'
  | 'userByEmail' | 'createUser' | 'hasPassword' | 'invite' | 'removeSecondFactors'>;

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

/**
 * A business in the list: whether its sign-in (its roles) exists, null when the sign-in service does not say; the
 * languages its portals speak.
 */
export interface Summary {
  id: string;
  name: string;
  status: string;
  currency: string | null;
  offerings: string[];
  hosts: Host[];
  signIn: boolean | null;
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

/** A business with who works for it; null when the sign-in service does not say. */
export type Details = Summary & { people: Person[] | null };

export interface OwnerInput {
  email?: string;
  firstName?: string;
  lastName?: string;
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
    private readonly zitadel: SignInService,
    /** pta-customer, which writes the businesses' e-mails; nothing else of it is the console's to ask */
    private readonly customers: Service,
    /** the address a portal of the business is reached at, from its host */
    private readonly originOf: (host: string, portal: string) => string,
  ) {}

  async all(): Promise<Summary[]> {
    const list = await this.tenants.get<Json[]>('/tenants').catch(relayed('RegistryUnavailable'));
    const roles = await this.roleKeys();
    return list.map((t) => summary(t, roles && hasRoles(roles, String(t.id))))
      .sort((a, b) => compare(a.name.toLowerCase(), b.name.toLowerCase()));
  }

  async one(id: string): Promise<Details> {
    const tenant = await this.tenants.get<Json>(`/tenants/${seg(id)}`).catch(relayed('RegistryUnavailable'));
    return this.details(id, tenant);
  }

  private async details(id: string, tenant: Json): Promise<Details> {
    const roles = await this.roleKeys();
    const people = roles && await this.people(id).catch((failure) => {
      log.warn(`who works for ${id} could not be read: ${String(failure)}`);
      return null;
    });
    return { ...summary(tenant, roles && hasRoles(roles, id)), people };
  }

  /** Registers a new business: its slug is nobody's yet, and is its for good. */
  async register(id: string, input: Input | undefined): Promise<Details> {
    return this.save(id, input, true);
  }

  /**
   * Changes the business in pta-tenant, keeping what the console does not edit, then makes sure its sign-in exists: its
   * roles, and its hosts among those its portals' apps come back to. When that part does not work the business is saved
   * all the same, its {@code signIn} not true: saving it again finishes.
   */
  async save(id: string, input: Input | undefined, isNew = false): Promise<Details> {
    if (!input || typeof input.name !== 'string' || !input.name.trim()) throw refused('NameMissing');
    if (input.languages != null) {
      const unknown = input.languages.filter((l) => !LANGUAGES.includes(l));
      if (input.languages.length === 0 || unknown.length > 0) {
        throw refused('LanguagesInvalid');
      }
      if (input.defaultLanguage != null && !input.languages.includes(input.defaultLanguage)) {
        throw refused('LanguagesInvalid');
      }
    }
    const saved = await (isNew ? this.create(id, input) : this.write(id, input)).catch(relayed('RegistryUnavailable'));
    const ready = await this.signIn(id, saved).then(() => true, () => false);
    const details = await this.details(id, saved);
    return ready ? details : { ...details, signIn: false };
  }

  /** Written only if there is none of this slug at that moment (version 0): never over another business. */
  private async create(id: string, input: Input): Promise<Json> {
    try {
      return await this.tenants.put<Json>(`/tenants/${seg(id)}`, { body: { ...edited({ id }, input), version: 0 } });
    } catch (failure) {
      throw isStatus(failure, 412) ? refused('SlugTaken') : failure;
    }
  }

  /**
   * Writes what the operator sets on the business as it is registered now; made anew on it, twice at most, when it
   * changed since it was read (pta-tenant's 412): what its owner words meanwhile is kept.
   */
  private async write(id: string, input: Input, left = 2): Promise<Json> {
    const tenant = edited(await this.tenants.get<Json>(`/tenants/${seg(id)}`), input);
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
      .catch(relayed('RegistryUnavailable'));
    return files.sort((a, b) => compare(a.name, b.name));
  }

  /** A file of the business's brand, its bytes and type. */
  async file(id: string, name: string) {
    return this.tenants.bytes(`/tenants/${seg(id)}/assets/${seg(fileName(name))}`)
      .catch(relayed('RegistryUnavailable', 'FileUnknown'));
  }

  /** Adds or replaces a file of the business's brand; its type follows from its name. */
  async saveFile(id: string, name: string, data: Buffer | undefined): Promise<BrandFile> {
    const type = FILE_TYPES[fileName(name).split('.').pop()!];
    if (!data || !Buffer.isBuffer(data) || data.length === 0) throw refused('FileEmpty');
    if (data.length > MAX_FILE) throw refused('FileTooLarge');
    return this.tenants.put<BrandFile>(`/tenants/${seg(id)}/assets/${seg(name)}`, { bytes: { contentType: type, data } })
      .catch(relayed('RegistryUnavailable'));
  }

  /** Removes a file of the business's brand. */
  async removeFile(id: string, name: string): Promise<void> {
    await this.tenants.delete(`/tenants/${seg(id)}/assets/${seg(fileName(name))}`)
      .catch(relayed('RegistryUnavailable', 'FileUnknown'));
  }

  /**
   * Makes someone an owner of the business; what else they are, here and elsewhere, stays. Coaches and staff are the
   * owners' to add, in their back office. Someone the platform does not know gets an account, and an e-mail to choose
   * their password; who signs in already keeps their account, and is not written to.
   *
   * {@code told}: false when the invitation did not leave (they are an owner all the same), null when there was none to send.
   */
  async addOwner(id: string, input: OwnerInput | undefined): Promise<{ business: Details; told: boolean | null }> {
    const email = typeof input?.email === 'string' ? input.email.trim().toLowerCase() : '';
    if (!EMAIL.test(email)) throw refused('InvalidAddress');
    const tenant = await this.tenants.get<Json>(`/tenants/${seg(id)}`).catch(relayed('RegistryUnavailable'));
    await this.signIn(id, tenant);
    const told = await this.makeOwner(id, email, input!, tenant.brand?.defaultLanguage).catch(relayed('SignInUnavailable'));
    return { business: await this.details(id, tenant), told };
  }

  private async makeOwner(id: string, email: string, input: OwnerInput, language: string | undefined): Promise<boolean | null> {
    const found = await this.zitadel.userByEmail(email);
    const pending = !found || isPending(found);
    // somebody registered it and never proved it is theirs: they may not be who the operator means
    if (found && pending && await this.zitadel.hasPassword(found.userId)) throw refused('AccountUnconfirmed');
    const user = found?.userId ?? await this.account(email, input, language);
    const grant = await this.zitadel.grantOf(user);
    if (grant?.roleKeys?.includes(`${id}:owner`)) throw refused('AlreadyOwner');
    await this.zitadel.grant(user, grant, [...(grant?.roleKeys ?? []), `${id}:owner`]);
    if (!pending) return null;
    return this.zitadel.invite(user, id, 'BACKOFFICE').then(() => true, (failure) => {
      log.warn(`an owner's invitation did not leave: ${String(failure)}`);
      return false;
    });
  }

  /** A new account. Zitadel needs both names: the address's local part stands for one not given. */
  private async account(email: string, input: OwnerInput, language: string | undefined): Promise<string> {
    const local = email.substring(0, email.indexOf('@'));
    const created = await this.zitadel.createUser(email, blankToNull(input.firstName) ?? local, blankToNull(input.lastName) ?? local, language);
    log.info(`account ${created} created`);
    return created;
  }

  /** They no longer own the business; what else they are, here and elsewhere, stays. It keeps one owner at least. */
  async removeOwner(id: string, user: string): Promise<Details> {
    const { grant, owners } = await this.owner(id, user);
    if (owners === 1) throw refused('LastOwner');
    await this.zitadel.grant(user, grant, (grant.roleKeys ?? []).filter((key) => key !== `${id}:owner`)).catch(relayed('SignInUnavailable'));
    return this.one(id);
  }

  /** The invitation once more, to an owner who has not accepted yet; the link of before no longer works. */
  async inviteOwner(id: string, user: string): Promise<void> {
    await this.owner(id, user);
    const [account]: ZitadelUser[] = await this.zitadel.users([user]).catch(relayed('SignInUnavailable'));
    if (!isPending(account)) throw refused('NotWaiting');
    await this.zitadel.invite(user, id, 'BACKOFFICE').catch(relayed('InvitationNotSent'));
  }

  /**
   * Someone of the business lost their phone: their password is enough until they set up another second factor.
   * {@code told}: whether the e-mail left; the second factor is gone all the same.
   */
  async resetSecondFactor(id: string, user: string, by: string | undefined): Promise<{ told: boolean }> {
    const grant = await this.zitadel.grantOf(user).catch(relayed('SignInUnavailable', 'NotInBusiness'));
    if (!ROLES.some((role) => grant?.roleKeys?.includes(`${id}:${role}`))) throw refused('NotInBusiness');
    if (!await this.zitadel.removeSecondFactors(user).catch(relayed('SignInUnavailable', 'NotInBusiness'))) throw refused('NoSecondFactor');
    log.info(`second factor of ${user} removed by ${by}`);
    try {
      const [account] = await this.zitadel.users([user]);
      await this.customers.post('/second-factor-removals', {
        tenant: id, body: { address: account?.human?.email?.email, language: account?.human?.profile?.preferredLanguage },
      });
      return { told: true };
    } catch (failure) {
      // never who
      log.warn(`someone was not told that their second factor was removed: ${String(failure)}`);
      return { told: false };
    }
  }

  /** The owner's grant, and how many owners there are. */
  private async owner(id: string, user: string): Promise<{ grant: Grant; owners: number }> {
    const owners = (await this.zitadel.grants().catch(relayed('SignInUnavailable'))).filter((g) => g.roleKeys?.includes(`${id}:owner`));
    const grant = owners.find((g) => g.userId === user);
    if (!grant) throw refused('NotAnOwner');
    return { grant, owners: owners.length };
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
      return relayed('SignInUnavailable')(failure);
    }
  }

  private async people(id: string): Promise<Person[]> {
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
        pending: isPending(u),
      };
    }).sort((a, b) => compare(a.email ?? '', b.email ?? ''));
  }

  /** The project's roles; null when the sign-in service does not answer: the businesses are shown without. */
  private async roleKeys(): Promise<string[] | null> {
    return this.zitadel.roles().catch((failure) => {
      log.warn(`the businesses' roles could not be read: ${String(failure)}`);
      return null;
    });
  }
}

/** The business with what the operator sets, the rest as it is. */
function edited(existing: Json, input: Input): Json {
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
  return tenant;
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

function summary(t: Json, signIn: boolean | null): Summary {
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
    throw refused('FileNameInvalid');
  }
  return name;
}


function compare(a: string, b: string): number {
  return a < b ? -1 : a > b ? 1 : 0;
}

function blankToNull(value: string | undefined): string | null {
  return value == null || !value.trim() ? null : value.trim();
}
