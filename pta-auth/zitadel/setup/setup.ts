/**
 * Brings a Zitadel instance to what the platform needs, as an instance file describes it (dev.json, <instance>.json):
 * the project pta with its roles (operator, and per business <slug>:owner, <slug>:staff, <slug>:coach), the portals'
 * OIDC apps with their redirect URIs, the portals' machine users (pta-registration, pta-console), the login policy,
 * the languages, the SMTP server and, for development, the test accounts. It can run again: what exists is kept or
 * brought up to date, never removed (redirect URIs and roles the console added stay).
 *
 *   ZITADEL_URL=http://localhost:8280 ZITADEL_TOKEN_FILE=<PAT of the setup account> \
 *     npx tsx pta-auth/zitadel/setup/setup.ts <instance file> <env file to write>
 *
 * The env file gets the apps' and machine users' client ids and secrets (PTA_<KEY>_CLIENT_ID, PTA_<KEY>_CLIENT_SECRET),
 * PTA_OIDC_URL and PTA_ZITADEL_PROJECT_ID. A secret is only known when made: one already in the env file for the same
 * client id is kept, otherwise a new one is made (and the old one stops working).
 * Environment: ZITADEL_URL, ZITADEL_TOKEN or ZITADEL_TOKEN_FILE; PTA_SMTP_PASSWORD when the SMTP server needs one.
 */
import { existsSync, readFileSync, writeFileSync } from 'node:fs';
import { pathToFileURL } from 'node:url';
import { seg, Service, ServiceError } from '@pta/portal-kit';

/** The roles every business gives, as project roles <slug>:<role>. */
export const BUSINESS_ROLES = ['owner', 'staff', 'coach'] as const;

export interface Instance {
  /** http redirect URIs allowed (development only) */
  devMode?: boolean;
  defaultLanguage: string;
  languages: string[];
  smtp?: { host: string; tls: boolean; from: string; fromName: string; user?: string };
  /** platform roles (not of a business) */
  roles: string[];
  /** the businesses whose roles are made here (development); otherwise the console makes them */
  businesses?: string[];
  /** the portals: their OIDC apps, signing in from these origins (redirect <origin>/login, back to <origin>/) */
  apps: { key: string; name: string; origins: string[] }[];
  /** the portals' machine users (client credentials) and their roles in the platform's organization */
  machines: { key: string; name: string; orgRoles: string[] }[];
  /** test accounts (development) */
  users?: {
    /** its id, when the dev data names it (e.g. a coach's account in pta-booking's seed) */
    id?: string;
    email: string;
    givenName: string;
    familyName: string;
    password: string;
    roles?: string[];
    metadata?: Record<string, string>;
  }[];
}

export const PROJECT = 'pta';

/** Zitadel's API, as the setup account (its PAT). */
export class Zitadel {
  private readonly api: Service;
  private readonly headers: Record<string, string>;

  constructor(readonly url: string, token: string) {
    this.api = new Service('zitadel', url, 15_000);
    this.headers = { Authorization: `Bearer ${token}` };
  }

  get<T = any>(path: string): Promise<T> {
    return this.api.get(path, { headers: this.headers });
  }

  post<T = any>(path: string, body: unknown = {}): Promise<T> {
    return this.api.post(path, { body, headers: this.headers });
  }

  put<T = any>(path: string, body: unknown = {}): Promise<T> {
    return this.api.put(path, { body, headers: this.headers });
  }

  delete<T = any>(path: string): Promise<T> {
    return this.api.delete(path, { headers: this.headers });
  }

  /** A change; "nothing changed" (400 with a NotChanged error, or COMMAND-1m88i) is no failure. */
  async update(method: 'PUT' | 'POST', path: string, body: unknown = {}): Promise<void> {
    try {
      await (method === 'PUT' ? this.put(path, body) : this.post(path, body));
    } catch (failure) {
      const text = failure instanceof ServiceError ? JSON.stringify(failure.body) : '';
      if (!(failure instanceof ServiceError && failure.status === 400 && /NotChanged|not been changed|1m88i/i.test(text))) throw failure;
    }
  }

  /** Like post, but "already exists" (409) is no failure. */
  async ensure(path: string, body: unknown): Promise<void> {
    try {
      await this.post(path, body);
    } catch (failure) {
      if (!(failure instanceof ServiceError && failure.status === 409)) throw failure;
    }
  }
}

function equals(name: string) {
  return { name, method: 'TEXT_QUERY_METHOD_EQUALS' };
}

export async function project(z: Zitadel): Promise<string> {
  const found = await z.post('/management/v1/projects/_search', { queries: [{ nameQuery: equals(PROJECT) }] });
  const existing = found.result?.[0];
  // roles in the tokens without asking for them; no project check: a customer has no role and signs in all the same
  const settings = { name: PROJECT, projectRoleAssertion: true, projectRoleCheck: false, hasProjectCheck: false };
  if (existing) {
    await z.update('PUT', `/management/v1/projects/${seg(existing.id)}`, settings);
    return existing.id;
  }
  return (await z.post('/management/v1/projects', settings)).id;
}

export async function roles(z: Zitadel, projectId: string, keys: string[]): Promise<void> {
  const found = await z.post(`/management/v1/projects/${seg(projectId)}/roles/_search`, { query: { limit: 1000 } });
  const existing = new Set<string>((found.result ?? []).map((r: { key: string }) => r.key));
  const missing = keys.filter((k) => !existing.has(k));
  if (missing.length) {
    await z.post(`/management/v1/projects/${seg(projectId)}/roles/_bulk`, {
      roles: missing.map((key) => ({ key, displayName: key, group: key.includes(':') ? key.split(':')[0] : 'platform' })),
    });
  }
}

/** An OIDC app of a portal; its client id, and its secret when made here. */
async function app(z: Zitadel, projectId: string, a: Instance['apps'][number], devMode: boolean, known: Map<string, string>) {
  const base = `/management/v1/projects/${seg(projectId)}/apps`;
  const found = await z.post(`${base}/_search`, { queries: [{ nameQuery: equals(a.name) }] });
  const existing = found.result?.find((r: { name: string }) => r.name === a.name);
  const union = (have: string[] | undefined, want: string[]) => [...new Set([...(have ?? []), ...want])];
  const config = (have?: { redirectUris?: string[]; postLogoutRedirectUris?: string[] }) => ({
    redirectUris: union(have?.redirectUris, a.origins.map((o) => `${o}/login`)),
    postLogoutRedirectUris: union(have?.postLogoutRedirectUris, a.origins.map((o) => `${o}/`)),
    responseTypes: ['OIDC_RESPONSE_TYPE_CODE'],
    grantTypes: ['OIDC_GRANT_TYPE_AUTHORIZATION_CODE', 'OIDC_GRANT_TYPE_REFRESH_TOKEN'],
    appType: 'OIDC_APP_TYPE_WEB',
    authMethodType: 'OIDC_AUTH_METHOD_TYPE_BASIC',
    devMode,
    accessTokenType: 'OIDC_TOKEN_TYPE_JWT',
    accessTokenRoleAssertion: true,
    idTokenRoleAssertion: true,
    idTokenUserinfoAssertion: true,
  });
  if (!existing) {
    const made = await z.post(`${base}/oidc`, { name: a.name, ...config() });
    return { clientId: made.clientId as string, clientSecret: made.clientSecret as string };
  }
  await z.update('PUT', `${base}/${seg(existing.id)}/oidc_config`, config(existing.oidcConfig));
  const clientId: string = existing.oidcConfig.clientId;
  const secret = known.get(clientId);
  if (secret) return { clientId, clientSecret: secret };
  const made = await z.post(`${base}/${seg(existing.id)}/oidc_config/_generate_client_secret`);
  return { clientId, clientSecret: made.clientSecret as string };
}

export async function userByName(z: Zitadel, userName: string): Promise<any | undefined> {
  const found = await z.post('/v2/users', { queries: [{ userNameQuery: { userName, method: 'TEXT_QUERY_METHOD_EQUALS' } }] });
  return found.result?.[0];
}

/** A machine user of a portal (client credentials): its client id, and its secret when made here. */
async function machine(z: Zitadel, m: Instance['machines'][number], known: Map<string, string>) {
  let user = await userByName(z, m.name);
  if (!user) {
    const made = await z.post('/management/v1/users/machine', { userName: m.name, name: m.name, accessTokenType: 'ACCESS_TOKEN_TYPE_JWT' });
    user = { userId: made.userId };
    // its client id is its name, alike in every Zitadel: a secret known by it is another Zitadel's
    known.delete(m.name);
  }
  const membership = { userId: user.userId, roles: m.orgRoles };
  await z.ensure('/management/v1/orgs/me/members', membership);
  await z.update('PUT', `/management/v1/orgs/me/members/${seg(user.userId)}`, { roles: m.orgRoles });
  const clientId = m.name;
  const secret = known.get(clientId);
  if (secret) return { clientId, clientSecret: secret };
  const made = await z.put(`/management/v1/users/${seg(user.userId)}/secret`);
  return { clientId: made.clientId as string, clientSecret: made.clientSecret as string };
}

/** An account signing in with a password (verified e-mail), with its metadata and its roles in the project; its id. */
export async function testUser(z: Zitadel, projectId: string, u: NonNullable<Instance['users']>[number]): Promise<string> {
  let user = await userByName(z, u.email);
  if (!user) {
    user = await z.post('/v2/users/human', {
      ...(u.id ? { userId: u.id } : {}),
      username: u.email,
      profile: { givenName: u.givenName, familyName: u.familyName },
      email: { email: u.email, isVerified: true },
      password: { password: u.password, changeRequired: false },
    });
  } else {
    await z.update('POST', `/v2/users/${seg(user.userId)}/password`, { newPassword: { password: u.password, changeRequired: false } });
  }
  for (const [key, value] of Object.entries(u.metadata ?? {})) {
    await z.update('POST', `/management/v1/users/${seg(user.userId)}/metadata/${seg(key)}`, { value: Buffer.from(value).toString('base64') });
  }
  if (!u.roles?.length) return user.userId;
  const grants = await z.post('/management/v1/users/grants/_search', {
    queries: [{ userIdQuery: { userId: user.userId } }, { projectIdQuery: { projectId } }],
  });
  const grant = grants.result?.[0];
  if (grant) await z.update('PUT', `/management/v1/users/${seg(user.userId)}/grants/${seg(grant.id)}`, { roleKeys: u.roles });
  else await z.post(`/management/v1/users/${seg(user.userId)}/grants`, { projectId, roleKeys: u.roles });
  return user.userId;
}

async function loginPolicy(z: Zitadel): Promise<void> {
  const current = (await z.get('/admin/v1/policies/login')).policy;
  const wanted = {
    ...current,
    allowUsernamePassword: true,
    // customers sign up on a business's site
    allowRegister: true,
    allowExternalIdp: false,
    // for every account or none: which portals ask for a second factor is the sign-in pages' to say (PTA_MFA_PORTALS)
    forceMfa: false,
    hidePasswordReset: false,
    // no hint whether an address has an account
    ignoreUnknownUsernames: true,
    allowDomainDiscovery: false,
    disableLoginWithEmail: false,
    disableLoginWithPhone: true,
    // e-mail and password only, as the agency's sign-in always was (no passkeys offered at sign-up)
    passwordlessType: 'PASSWORDLESS_TYPE_NOT_ALLOWED',
  };
  await z.update('PUT', '/admin/v1/policies/login', wanted);
}

/** An authenticator app, or the device itself (fingerprint, face, security key); no code by e-mail or SMS. */
const SECOND_FACTORS = ['SECOND_FACTOR_TYPE_OTP', 'SECOND_FACTOR_TYPE_U2F'];

async function secondFactors(z: Zitadel): Promise<void> {
  const allowed: string[] = (await z.post('/admin/v1/policies/login/second_factors/_search', {})).result ?? [];
  for (const type of SECOND_FACTORS.filter((t) => !allowed.includes(t))) await z.post('/admin/v1/policies/login/second_factors', { type });
  for (const type of allowed.filter((t) => !SECOND_FACTORS.includes(t))) await z.delete(`/admin/v1/policies/login/second_factors/${seg(type)}`);
}

/**
 * Wrong codes before an account is locked: who tries them has its password already. An owner or an operator unlocks it
 * by removing its second factor. Not for wrong passwords: anybody could lock anybody's account out.
 */
const WRONG_CODES = 10;

async function lockout(z: Zitadel): Promise<void> {
  const { maxPasswordAttempts = 0, maxOtpAttempts = 0 } = (await z.get('/admin/v1/policies/lockout')).policy;
  if (Number(maxPasswordAttempts) === 0 && Number(maxOtpAttempts) === WRONG_CODES) return;
  await z.update('PUT', '/admin/v1/policies/password/lockout', { maxPasswordAttempts: 0, maxOtpAttempts: WRONG_CODES });
}

/** How long the portals trust the roles they were told: someone taken off a team loses its portals within that time. */
const ACCESS = '900s';

async function tokens(z: Zitadel): Promise<void> {
  const { accessTokenLifetime, idTokenLifetime, refreshTokenIdleExpiration, refreshTokenExpiration } =
    (await z.get('/admin/v1/settings/oidc')).settings;
  if (accessTokenLifetime === ACCESS) return;
  await z.update('PUT', '/admin/v1/settings/oidc',
    { accessTokenLifetime: ACCESS, idTokenLifetime, refreshTokenIdleExpiration, refreshTokenExpiration });
}

async function languages(z: Zitadel, instance: Instance): Promise<void> {
  await z.update('PUT', '/admin/v1/restrictions', { allowedLanguages: { list: instance.languages } });
  await z.update('PUT', `/admin/v1/languages/default/${seg(instance.defaultLanguage)}`);
}

async function smtp(z: Zitadel, s: NonNullable<Instance['smtp']>): Promise<void> {
  const body = {
    senderAddress: s.from,
    senderName: s.fromName,
    tls: s.tls,
    host: s.host,
    user: s.user ?? '',
    password: process.env.PTA_SMTP_PASSWORD ?? '',
    description: 'pta',
  };
  const found = await z.post('/admin/v1/email/_search', {});
  const existing = (found.result ?? []).find((p: { description?: string }) => p.description === 'pta');
  const id: string = existing ? existing.id : (await z.post('/admin/v1/email/smtp', body)).id;
  if (existing) {
    const { password, ...rest } = body;
    await z.update('PUT', `/admin/v1/email/smtp/${seg(id)}`, rest);
    if (password) await z.update('PUT', `/admin/v1/email/smtp/${seg(id)}/password`, { password });
  }
  if (existing?.state !== 'EMAIL_PROVIDER_ACTIVE') await z.update('POST', `/admin/v1/email/${seg(id)}/_activate`);
}

function readEnv(file: string): Map<string, string> {
  const values = new Map<string, string>();
  if (!existsSync(file)) return values;
  for (const line of readFileSync(file, 'utf8').split('\n')) {
    const at = line.indexOf('=');
    if (at > 0 && !line.startsWith('#')) values.set(line.slice(0, at), line.slice(at + 1));
  }
  return values;
}

/** The secrets already written for each client id (from the env file). */
function knownSecrets(env: Map<string, string>): Map<string, string> {
  const known = new Map<string, string>();
  for (const [name, value] of env) {
    if (!name.endsWith('_CLIENT_ID')) continue;
    const secret = env.get(name.replace(/_CLIENT_ID$/, '_CLIENT_SECRET'));
    if (secret) known.set(value, secret);
  }
  return known;
}

export async function setup(z: Zitadel, instance: Instance, envFile: string): Promise<void> {
  const known = knownSecrets(readEnv(envFile));
  const out: string[] = ['# written by pta-auth/zitadel/setup/setup.ts: client ids and secrets, keep it private', `PTA_OIDC_URL=${z.url}`];

  await loginPolicy(z);
  await secondFactors(z);
  await lockout(z);
  await tokens(z);
  await languages(z, instance);
  if (instance.smtp) await smtp(z, instance.smtp);

  const projectId = await project(z);
  out.push(`PTA_ZITADEL_PROJECT_ID=${projectId}`);
  const businessRoles = (instance.businesses ?? []).flatMap((slug) => BUSINESS_ROLES.map((r) => `${slug}:${r}`));
  await roles(z, projectId, [...instance.roles, ...businessRoles]);

  for (const a of instance.apps) {
    const { clientId, clientSecret } = await app(z, projectId, a, instance.devMode ?? false, known);
    out.push(`PTA_${a.key}_CLIENT_ID=${clientId}`, `PTA_${a.key}_CLIENT_SECRET=${clientSecret}`);
  }
  for (const m of instance.machines) {
    const { clientId, clientSecret } = await machine(z, m, known);
    out.push(`PTA_${m.key}_CLIENT_ID=${clientId}`, `PTA_${m.key}_CLIENT_SECRET=${clientSecret}`);
  }
  for (const u of instance.users ?? []) await testUser(z, projectId, u);

  writeFileSync(envFile, `${out.join('\n')}\n`, { mode: 0o600 });
}

/** The API of the instance in ZITADEL_URL, as ZITADEL_TOKEN (or the PAT in ZITADEL_TOKEN_FILE). */
export function zitadelFromEnv(): Zitadel {
  const url = process.env.ZITADEL_URL;
  const token = process.env.ZITADEL_TOKEN
    ?? (process.env.ZITADEL_TOKEN_FILE ? readFileSync(process.env.ZITADEL_TOKEN_FILE, 'utf8').trim() : undefined);
  if (!url || !token) throw new Error('ZITADEL_URL and ZITADEL_TOKEN (or ZITADEL_TOKEN_FILE) are needed');
  return new Zitadel(url.replace(/\/+$/, ''), token);
}

async function main(): Promise<void> {
  const [instanceFile, envFile] = process.argv.slice(2);
  if (!instanceFile || !envFile) throw new Error('usage: setup.ts <instance file> <env file to write>');
  const z = zitadelFromEnv();
  const instance = JSON.parse(readFileSync(instanceFile, 'utf8')) as Instance;
  await setup(z, instance, envFile);
  console.log(`Zitadel at ${z.url} set up; client ids and secrets in ${envFile}`);
}

// run as a script (not when another script imports its helpers, as demo/demo.ts does)
if (process.argv[1] && import.meta.url === pathToFileURL(process.argv[1]).href) main().catch((failure) => {
  const body = failure instanceof ServiceError ? ` ${JSON.stringify(failure.body)}` : '';
  console.error(`setup failed: ${String(failure)}${body}`);
  process.exit(1);
});
