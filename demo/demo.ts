/**
 * Demo businesses: made-up businesses, with their brand, catalogue, planning, customers and accounts, to show the
 * platform. Each is described by demo/businesses/<slug>/<slug>.json, its slug starting with "demo-"; this script touches no
 * other business, and pta-tenant marks them "demo" (no online payment; only a demo business can be removed).
 *
 *   npx tsx demo/demo.ts add    <slug ...|all> [--dry-run]   registers it, its brand and accounts; its content if it has none
 *   npx tsx demo/demo.ts reset  <slug ...|all> [--dry-run]   back to its file: brand, passwords, content (planning from today)
 *   npx tsx demo/demo.ts remove <slug ...|all> [--dry-run]   its content, accounts, roles, redirect URIs, then the business
 *   npx tsx demo/demo.ts list                                which demo businesses exist
 *
 * demo/demo.sh runs it against the cluster (port-forwards, the setup account's PAT). Environment:
 *   PTA_TENANT_URL, PTA_BOOKING_URL, PTA_SHOPPING_URL, PTA_CUSTOMER_URL   the services (default: the dev stack's)
 *   ZITADEL_URL, ZITADEL_TOKEN or ZITADEL_TOKEN_FILE                      Zitadel, as its setup account
 *   DEMO_DOMAIN   e.g. operhythm.online: the sites at https://<slug>.<domain>, the back office at
 *                 https://<slug>.office.<domain>, the workspace at https://<slug>.coach.<domain> (another label
 *                 than office or coach in the business's file: "hosts": {"coach": "instructor"});
 *                 unset: the dev stack's http://<slug>.localhost:8081, :8085, :8087
 *
 * The accounts' passwords are made the first time and kept in demo/.passwords.env (git-ignored), with their e-mails;
 * a rerun keeps them, reset sets them again, remove deletes their lines.
 */
import { createHash, randomBytes } from 'node:crypto';
import { existsSync, readdirSync, readFileSync, writeFileSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';
import { callsAs, seg, Service, ServiceError, TENANT_HEADER } from '@pta/portal-kit';
import { PROJECT, testUser, userByName, roles as ensureRoles, type Zitadel, zitadelFromEnv } from '../pta-auth/zitadel/setup/setup.ts';
import { type BrandFile, brandFiles, type Look } from './brand.ts';

type Json = Record<string, any>;

interface Person {
  key: string;
  first: string;
  last: string;
  roles: string[];
  bio?: string;
  availability?: { week: { day: string; from: string; to: string; formats: string[] }[]; bufferMinutes?: number; noticeMinutes?: number; stepMinutes?: number };
}

interface Article {
  key: string;
  name: string;
  description: string;
  price: number;
  profile: string[];
  grants?: string[];
  quota?: { min: number; max: number };
  course?: Json;
  appointment?: { durationMinutes: number; maxPeople: number; equipmentIncluded: boolean; formats: { format: string; price: number }[] };
}

interface Customer {
  first: string;
  last: string;
  gender: string;
  birth: string;
  zip: string;
  city: string;
  holds: string[];
  account?: boolean;
}

interface Business {
  id: string;
  name: string;
  currency: string;
  offerings: string[];
  languages: string[];
  defaultLanguage: string;
  look: Look;
  tagline: Record<string, string>;
  subline: Record<string, string>;
  contact: Json;
  links: Record<string, string>;
  texts: Record<string, Record<string, string>>;
  /** On the cluster, the label after the slug where a portal is when not the usual one: office for the back office, coach for the workspace. */
  hosts?: { office?: string; coach?: string };
  people: Person[];
  venues: { key: string; name: string; address: string; country: string; accessNotes?: string; position?: { latitude: number; longitude: number } }[];
  articles: Article[];
  timetable: { article: string; title: string; days: string[]; start: string; stop: string; venue: string; coach: string; minSeats?: number; maxSeats?: number }[];
  customers: Customer[];
  appointments?: { customer: number; article: string; format?: string; inDays: number }[];
}

const HERE = dirname(fileURLToPath(import.meta.url));
const BUSINESSES = join(HERE, 'businesses');
/** A business's file, in its folder: businesses/<slug>/<slug>.json, next to its own pictures. */
const fileOf = (slug: string) => join(BUSINESSES, slug, `${slug}.json`);
const PASSWORDS = join(HERE, '.passwords.env');
/** The only businesses this script touches. */
const SLUG = /^demo-[a-z0-9](?:[a-z0-9-]{0,56}[a-z0-9])?$/;
/** The portals' apps at Zitadel, by the portal their hosts are of. */
const APPS: Record<string, string> = { WWW: 'pta-www', BACKOFFICE: 'pta-backoffice', WORKSPACE: 'pta-workspace' };
const DEV_PORTS: Record<string, number> = { WWW: 8081, BACKOFFICE: 8085, WORKSPACE: 8087 };
/** The OIDC settings Zitadel takes back when an app changes (the console's list). */
const OIDC_SETTINGS = [
  'redirectUris', 'responseTypes', 'grantTypes', 'appType', 'authMethodType', 'postLogoutRedirectUris', 'devMode',
  'accessTokenType', 'accessTokenRoleAssertion', 'idTokenRoleAssertion', 'idTokenUserinfoAssertion', 'clockSkew',
  'additionalOrigins', 'skipNativeAppSuccessPage', 'backChannelLogoutUri', 'loginVersion',
];
/** The planning: sessions over these days, from tomorrow. */
const PLANNING_DAYS = 28;
const DAYS = ['SUNDAY', 'MONDAY', 'TUESDAY', 'WEDNESDAY', 'THURSDAY', 'FRIDAY', 'SATURDAY'];

// what is done here, a business does in its back office: as it, with its key (needless when the services ask nobody)
callsAs('pta-backoffice-portal', process.env.PTA_CALLER_KEY);

const env = (key: string, fallback: string) => process.env[key] || fallback;
const services = {
  tenant: new Service('pta-tenant', env('PTA_TENANT_URL', 'http://localhost:8086'), 30_000),
  booking: new Service('pta-booking', env('PTA_BOOKING_URL', 'http://localhost:8080'), 30_000),
  shopping: new Service('pta-shopping', env('PTA_SHOPPING_URL', 'http://localhost:8083'), 30_000),
  customer: new Service('pta-customer', env('PTA_CUSTOMER_URL', 'http://localhost:8082'), 30_000),
};
type ServiceName = keyof typeof services;
const domain = process.env.DEMO_DOMAIN?.trim() || undefined;

// ---- the run: what it writes, or only says with --dry-run ------------------------------------------------------

let dry = false;
let fakes = 0;

function say(line: string): void {
  console.log(line);
}

/** A change to a service, for the business; with --dry-run only said (a made-up id coming back). */
async function write<T = any>(method: 'POST' | 'PUT' | 'DELETE', service: ServiceName, slug: string, path: string,
  options: { body?: unknown; bytes?: { contentType: string; data: Buffer }; query?: Record<string, string> } = {}): Promise<T> {
  if (dry) {
    say(`  would ${method} ${service} ${path}`);
    return { id: uuid(`dry-run/${fakes++}`) } as T;
  }
  const call = { ...options, headers: { [TENANT_HEADER]: slug } };
  const api = services[service];
  return method === 'POST' ? api.post<T>(path, call) : method === 'PUT' ? api.put<T>(path, call) : api.delete<T>(path, call);
}

function read<T = any>(service: ServiceName, slug: string, path: string, query?: Record<string, string>): Promise<T> {
  return services[service].get<T>(path, { query, headers: { [TENANT_HEADER]: slug } });
}

/** Undefined when the service answers 404. */
async function readOptional<T = any>(service: ServiceName, slug: string, path: string): Promise<T | undefined> {
  try {
    return await read<T>(service, slug, path);
  } catch (failure) {
    if (failure instanceof ServiceError && failure.status === 404) return undefined;
    throw failure;
  }
}

// ---- small helpers ------------------------------------------------------------------------------------------------

/** A stable UUID for a name (the same at each run): the id of a venue or an instructor. */
function uuid(name: string): string {
  const h = createHash('sha256').update(`pta-demo/${name}`).digest('hex');
  return `${h.substring(0, 8)}-${h.substring(8, 12)}-5${h.substring(13, 16)}-a${h.substring(17, 20)}-${h.substring(20, 32)}`;
}

function idOf(created: any): string {
  const id = typeof created?.id === 'string' ? created.id : created?.id?.id;
  if (typeof id !== 'string') throw new Error(`no id in ${JSON.stringify(created)}`);
  return id;
}

function isoDay(d: Date): string {
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
}

function plusDays(days: number): Date {
  const d = new Date();
  d.setHours(12, 0, 0, 0);
  d.setDate(d.getDate() + days);
  return d;
}

function ascii(text: string): string {
  return text.normalize('NFD').replace(/[\u0300-\u036f]/g, '').toLowerCase().replace(/[^a-z0-9]+/g, '');
}

function emailOf(slug: string, first: string, last: string): string {
  return `${ascii(first)}.${ascii(last)}@${slug}.example.com`;
}

/** The business's hosts in pta-tenant, and the address each portal is at. */
function hostsOf(slug: string): { host: string; portal: string; origin: string }[] {
  if (!domain) {
    return Object.keys(APPS).map((portal) => ({ host: `${slug}.localhost`, portal, origin: `http://${slug}.localhost:${DEV_PORTS[portal]}` }));
  }
  const of = (portal: string, host: string) => ({ host, portal, origin: `https://${host}` });
  const label = existsSync(fileOf(slug)) ? load(slug).hosts ?? {} : {};
  return [of('WWW', `${slug}.${domain}`), of('BACKOFFICE', `${slug}.${label.office ?? 'office'}.${domain}`),
    of('WORKSPACE', `${slug}.${label.coach ?? 'coach'}.${domain}`)];
}

function load(slug: string): Business {
  if (!SLUG.test(slug)) throw new Error(`${slug}: a demo business's slug starts with "demo-"`);
  const file = fileOf(slug);
  if (!existsSync(file)) throw new Error(`${slug}: no ${file}`);
  const business = JSON.parse(readFileSync(file, 'utf8')) as Business;
  if (business.id !== slug) throw new Error(`${file} describes ${business.id}, not ${slug}`);
  return business;
}

function allSlugs(): string[] {
  return readdirSync(BUSINESSES).filter((s) => SLUG.test(s) && existsSync(fileOf(s))).sort();
}

// ---- passwords: demo/.passwords.env ---------------------------------------------------------------------------------

function passwords(): Map<string, string> {
  const found = new Map<string, string>();
  if (!existsSync(PASSWORDS)) return found;
  for (const line of readFileSync(PASSWORDS, 'utf8').split('\n')) {
    const m = /^([A-Z0-9_]+)=(.*)$/.exec(line.trim());
    if (m) found.set(m[1], m[2]);
  }
  return found;
}

function savePasswords(all: Map<string, string>): void {
  if (dry) return;
  const lines = ['# The demo businesses\' accounts (demo/demo.ts): e-mail and password of each. Not in git.'];
  let business = '';
  for (const [key, value] of [...all.entries()].sort(([a], [b]) => a.localeCompare(b))) {
    const prefix = key.replace(/_[A-Z0-9]+_(EMAIL|PASSWORD)$/, '');
    if (prefix !== business) lines.push('', `# ${prefix.toLowerCase().replace(/_/g, '-')}`);
    business = prefix;
    lines.push(`${key}=${value}`);
  }
  writeFileSync(PASSWORDS, `${lines.join('\n')}\n`, { mode: 0o600 });
}

function passwordKey(slug: string, account: string): string {
  return `${slug}_${account}`.toUpperCase().replace(/-/g, '_');
}

/** A password Zitadel's default policy takes (upper and lower case, a digit, a symbol). */
function newPassword(): string {
  return `Demo-${randomBytes(9).toString('base64url')}-7!`;
}

// ---- accounts ---------------------------------------------------------------------------------------------------

interface Account {
  key: string;
  email: string;
  first: string;
  last: string;
  roles: string[];
}

function accountsOf(b: Business): Account[] {
  const people = b.people.map((p) => ({ key: p.key, email: emailOf(b.id, p.first, p.last), first: p.first, last: p.last, roles: p.roles }));
  const customers = b.customers.flatMap((c, i) => (c.account
    ? [{ key: `customer${i + 1}`, email: emailOf(b.id, c.first, c.last), first: c.first, last: c.last, roles: [] }] : []));
  return [...people, ...customers];
}

async function projectId(z: Zitadel): Promise<string> {
  const found = await z.post('/management/v1/projects/_search', { queries: [{ nameQuery: { name: PROJECT, method: 'TEXT_QUERY_METHOD_EQUALS' } }] });
  const id = found.result?.[0]?.id;
  if (!id) throw new Error(`Zitadel has no project ${PROJECT}: run its setup first`);
  return id;
}

/** Adds (or, with remove, takes away) the business's addresses among those the portals' apps come back to. */
async function redirects(z: Zitadel, project: string, slug: string, remove: boolean): Promise<void> {
  const apps = (await z.post(`/management/v1/projects/${seg(project)}/apps/_search`, { query: { limit: 100 } })).result ?? [];
  for (const [portal, name] of Object.entries(APPS)) {
    const app = apps.find((a: Json) => a.name === name);
    if (!app) continue;
    const origins = hostsOf(slug).filter((h) => h.portal === portal).map((h) => h.origin);
    const login = origins.map((o) => `${o}/login`);
    const back = origins.map((o) => `${o}/`);
    const current: Json = app.oidcConfig ?? {};
    const was = { redirectUris: current.redirectUris ?? [], postLogoutRedirectUris: current.postLogoutRedirectUris ?? [] };
    const next = remove
      ? { redirectUris: was.redirectUris.filter((u: string) => !login.includes(u)), postLogoutRedirectUris: was.postLogoutRedirectUris.filter((u: string) => !back.includes(u)) }
      : { redirectUris: [...new Set([...was.redirectUris, ...login])], postLogoutRedirectUris: [...new Set([...was.postLogoutRedirectUris, ...back])] };
    if (next.redirectUris.length === was.redirectUris.length && next.postLogoutRedirectUris.length === was.postLogoutRedirectUris.length) continue;
    const merged: Json = { ...current, ...next };
    const body = Object.fromEntries(OIDC_SETTINGS.filter((k) => merged[k] !== undefined).map((k) => [k, merged[k]]));
    if (dry) {
      say(`  would ${remove ? 'take' : 'add'} ${origins.join(', ')} ${remove ? 'from' : 'to'} ${name}'s redirect URIs`);
      continue;
    }
    await z.put(`/management/v1/projects/${seg(project)}/apps/${seg(app.id)}/oidc_config`, body);
    say(`  ${name}: ${remove ? 'no longer comes back to' : 'comes back to'} ${origins.join(', ')}`);
  }
}

/**
 * The business's roles and its addresses at Zitadel, its people's accounts with their roles and passwords (made the
 * first time, set again on each run); the accounts' Zitadel ids by key.
 */
async function signIn(z: Zitadel, b: Business, customerIds: Map<string, string> = new Map()): Promise<Map<string, string>> {
  const project = await projectId(z);
  const keys = ['owner', 'staff', 'coach'].map((r) => `${b.id}:${r}`);
  if (dry) say(`  would make the roles ${keys.join(', ')}`);
  else await ensureRoles(z, project, keys);
  await redirects(z, project, b.id, false);
  const stored = passwords();
  const ids = new Map<string, string>();
  for (const a of accountsOf(b)) {
    const key = passwordKey(b.id, a.key);
    const password = stored.get(`${key}_PASSWORD`) ?? newPassword();
    stored.set(`${key}_EMAIL`, a.email);
    stored.set(`${key}_PASSWORD`, password);
    const customer = customerIds.get(a.key);
    if (dry) {
      say(`  would set the account ${a.email} (${a.roles.join(', ') || 'customer'})`);
      ids.set(a.key, uuid(`dry-run/${a.email}`));
      continue;
    }
    const user = await testUser(z, project, {
      email: a.email, givenName: a.first, familyName: a.last, password,
      roles: a.roles.map((r) => `${b.id}:${r}`),
      ...(customer ? { metadata: { [`customers.${b.id}`]: customer } } : {}),
    });
    ids.set(a.key, user);
  }
  savePasswords(stored);
  return ids;
}

async function signOut(z: Zitadel, b: Business): Promise<void> {
  const project = await projectId(z);
  for (const a of accountsOf(b)) {
    const user = await userByName(z, a.email);
    if (!user) continue;
    if (dry) say(`  would delete the account ${a.email}`);
    else await z.delete(`/v2/users/${seg(user.userId)}`);
  }
  for (const role of ['owner', 'staff', 'coach']) {
    const key = `${b.id}:${role}`;
    if (dry) {
      say(`  would delete the role ${key}`);
      continue;
    }
    try {
      await z.delete(`/management/v1/projects/${seg(project)}/roles/${seg(key)}`);
    } catch (failure) {
      if (!(failure instanceof ServiceError && failure.status === 404)) throw failure;
    }
  }
  await redirects(z, project, b.id, true);
  const stored = passwords();
  const prefix = `${passwordKey(b.id, '')}`;
  for (const key of [...stored.keys()]) if (key.startsWith(prefix)) stored.delete(key);
  savePasswords(stored);
}

// ---- the business and its brand -----------------------------------------------------------------------------------

/** Registers the business as its file says (a demo one); refuses a business of the same slug that is not a demo. */
/** A brand file's name the portals look for, and what it is served as. */
const PICTURE = /^(logo\.(svg|png)|banner(-[1-9][0-9]?)?\.(jpg|webp|png|svg)|favicon\.(svg|png|ico))$/;
const TYPES: Record<string, string> = {
  jpg: 'image/jpeg', png: 'image/png', webp: 'image/webp', svg: 'image/svg+xml', ico: 'image/vnd.microsoft.icon',
};
const stem = (name: string) => name.replace(/\.[^.]+$/, '');

/** The made brand, with the pictures in the business's folder instead of the made ones of the same name (banner-1.jpg for banner-1.svg). */
function withPictures(slug: string, made: BrandFile[]): BrandFile[] {
  const own = readdirSync(join(BUSINESSES, slug)).filter((n) => PICTURE.test(n)).sort()
    .map((n): BrandFile => ({ name: n, contentType: TYPES[n.split('.').pop()!], data: readFileSync(join(BUSINESSES, slug, n)) }));
  const stems = new Set(own.map((f) => stem(f.name)));
  return [...made.filter((f) => !stems.has(stem(f.name))), ...own];
}

async function register(b: Business): Promise<void> {
  const existing = await readOptional<Json>('tenant', b.id, `/tenants/${seg(b.id)}`);
  if (existing && existing.demo !== true) throw new Error(`${b.id} exists and is not a demo business: left as it is`);
  const tenant = {
    id: b.id, name: b.name, status: 'ACTIVE', currency: b.currency, offerings: b.offerings, demo: true,
    hosts: hostsOf(b.id).map(({ host, portal }) => ({ host, portal })),
    brand: {
      tagline: b.tagline, subline: b.subline, languages: b.languages, defaultLanguage: b.defaultLanguage,
      contact: b.contact, links: b.links, bannerSeconds: 7, bannerPositions: [],
    },
  };
  await write('PUT', 'tenant', b.id, `/tenants/${seg(b.id)}`, { body: tenant });
  const files = withPictures(b.id, brandFiles(b.name, b.look, b.texts));
  const names = new Set(files.map((f) => f.name));
  // the owner's own pictures go: the brand is back to its file
  const present = existing ? await read<Json[]>('tenant', b.id, `/tenants/${seg(b.id)}/assets`) : [];
  for (const old of present) {
    if (!names.has(old.name)) await write('DELETE', 'tenant', b.id, `/tenants/${seg(b.id)}/assets/${seg(old.name)}`);
  }
  for (const f of files) {
    await write('PUT', 'tenant', b.id, `/tenants/${seg(b.id)}/assets/${seg(f.name)}`, { bytes: { contentType: f.contentType, data: f.data } });
  }
  say(`  ${existing ? 'brought back to its file' : 'registered'}, with ${files.length} brand files`);
}

// ---- content ------------------------------------------------------------------------------------------------------

async function hasContent(b: Business): Promise<boolean> {
  const articles = await read<Json[]>('shopping', b.id, '/articles').catch(() => []);
  return articles.length > 0;
}

/** Removes the business's sessions, customers (with their subscriptions), articles, instructors and venues. */
async function clear(b: Business): Promise<void> {
  const window = { from: isoDay(plusDays(-400)), to: isoDay(plusDays(400)) };
  const sessions = new Set<string>();
  for (const appointments of ['false', 'true']) {
    for (const s of await read<Json[]>('booking', b.id, '/sessions', { ...window, appointments })) sessions.add(String(s.id));
  }
  for (const id of sessions) await write('DELETE', 'booking', b.id, `/sessions/${seg(id)}`);
  const customers = await read<Json[]>('customer', b.id, '/customers');
  for (const c of customers) await write('DELETE', 'customer', b.id, `/customers/${seg(idOf(c))}`, { query: { force: 'true' } });
  const articles = await read<Json[]>('shopping', b.id, '/articles');
  for (const a of articles) await write('DELETE', 'shopping', b.id, `/articles/${seg(idOf(a))}`, { query: { force: 'true' } });
  for (const i of await read<Json[]>('booking', b.id, '/instructors')) await write('DELETE', 'booking', b.id, `/instructors/${seg(i.id)}`);
  for (const v of await read<Json[]>('booking', b.id, '/venues')) await write('DELETE', 'booking', b.id, `/venues/${seg(v.id)}`);
  say(`  cleared: ${sessions.size} sessions, ${customers.length} customers, ${articles.length} articles`);
}

function article(a: Article): Json {
  return {
    name: { content: a.name },
    description: { content: a.description },
    validity: { from: isoDay(plusDays(-30)), to: null },
    price: { value: a.price },
    profile: a.profile.map((name) => ({ name })),
    grants: (a.grants ?? []).map((name) => ({ name })),
    quota: a.quota ?? null,
    course: a.course ? { objectives: [], level: null, prerequisites: null, whatToBring: null, cancellationHours: null, ...a.course } : null,
    appointment: a.appointment ?? null,
  };
}

/** The business's content, from its file: venues, instructors, articles, planning, customers and their bookings. */
async function fill(b: Business, accounts: Map<string, string>): Promise<Map<string, string>> {
  const venues = new Map(b.venues.map((v) => [v.key, uuid(`${b.id}/venue/${v.key}`)]));
  for (const v of b.venues) {
    await write('PUT', 'booking', b.id, `/venues/${venues.get(v.key)}`, { body: { name: v.name, address: v.address, accessNotes: v.accessNotes ?? null, mapUrl: null, position: v.position ?? null, country: v.country } });
  }
  const instructors = new Map<string, string>();
  for (const p of b.people.filter((p) => p.roles.includes('coach'))) {
    const id = uuid(`${b.id}/instructor/${p.key}`);
    instructors.set(p.key, id);
    await write('PUT', 'booking', b.id, `/instructors/${id}`, { body: { name: `${p.first} ${p.last}`, bio: p.bio ?? null, account: accounts.get(p.key) ?? null } });
    if (p.availability) {
      const a = p.availability;
      await write('PUT', 'booking', b.id, `/instructors/${id}/availability`, {
        body: { week: a.week, daysOff: [], bufferMinutes: a.bufferMinutes ?? 15, noticeMinutes: a.noticeMinutes ?? 720, stepMinutes: a.stepMinutes ?? 30, homeAreas: [] },
      });
    }
  }

  const articles = new Map<string, string>();
  for (const a of b.articles) articles.set(a.key, idOf(await write('POST', 'shopping', b.id, '/articles', { body: article(a) })));

  // the planning: the weekly timetable over the coming weeks
  const sessions: { id: string; article: Article; day: number }[] = [];
  for (let d = 1; d <= PLANNING_DAYS; d++) {
    const date = plusDays(d);
    for (const t of b.timetable.filter((t) => t.days.includes(DAYS[date.getDay()]))) {
      const venue = b.venues.find((v) => v.key === t.venue)!;
      const created = await write('POST', 'booking', b.id, '/sessions', {
        body: {
          articleId: articles.get(t.article), title: t.title, day: isoDay(date), start: t.start, stop: t.stop, location: venue.name,
          minSeats: t.minSeats ?? null, maxSeats: t.maxSeats ?? null, instructorId: instructors.get(t.coach) ?? null,
          venueId: venues.get(t.venue), note: null,
        },
      });
      sessions.push({ id: idOf(created), article: b.articles.find((a) => a.key === t.article)!, day: d });
    }
  }

  // the customers, their subscriptions (asked for, then paid at the desk) and a few bookings in the coming sessions
  const today = isoDay(plusDays(0));
  const customers: string[] = [];
  const accountsOfCustomers = new Map<string, string>();
  let bookings = 0;
  for (const [i, c] of b.customers.entries()) {
    const id = idOf(await write('POST', 'customer', b.id, '/customers', {
      body: {
        salutation: null, firstName: { content: c.first }, lastName: { content: c.last }, birth: { date: c.birth }, gender: c.gender,
        delivery: { streetNo: null, zip: c.zip, city: c.city, region: null, country: 'CH' },
        email: { address: emailOf(b.id, c.first, c.last) }, phone: null, notes: 'Client de démonstration',
      },
    }));
    customers.push(id);
    if (c.account) accountsOfCustomers.set(`customer${i + 1}`, id);
    for (const hold of c.holds) {
      const request = await write('POST', 'customer', b.id, `/customers/${id}/subscription-requests`, { body: { articleId: articles.get(hold) } });
      await write('POST', 'customer', b.id, `/customers/${id}/subscription-requests/${seg(idOf(request))}/confirmation`, { query: { from: today } });
    }
    // group sessions their subscriptions give access to, in the next two weeks: a few each, spread out
    const gives = (a: Article, s: { article: Article }) => s.article.profile.every((p) => (a.grants ?? []).includes(p));
    const groupHeld = b.articles.filter((a) => c.holds.includes(a.key) && sessions.some((s) => gives(a, s)));
    if (groupHeld.length === 0) continue;
    // a pass keeps a credit; a subscription has none to count
    const credits = Math.max(...groupHeld.map((a) => (a.quota ? a.quota.max - 1 : 3)));
    const eligible = sessions.filter((s) => s.day <= 14 && groupHeld.some((a) => gives(a, s)));
    const picked = new Set<number>();
    for (let n = 0; picked.size < Math.min(credits, 3, eligible.length) && n < eligible.length * 2; n++) picked.add((i * 3 + n * 5) % eligible.length);
    for (const k of picked) {
      try {
        await write('POST', 'booking', b.id, `/sessions/${eligible[k].id}/bookings/${id}`);
        bookings++;
      } catch (failure) {
        say(`  (a booking of ${c.first} ${c.last} left out: ${failure instanceof ServiceError ? JSON.stringify(failure.body) : String(failure)})`);
      }
    }
  }

  // appointments in the coaches' free slots, for customers holding a pass for them
  let appointments = 0;
  for (const a of b.appointments ?? []) {
    const service = b.articles.find((x) => x.key === a.article)!;
    const format = a.format ?? service.appointment!.formats[0].format;
    if (dry) {
      say(`  would book an appointment ${service.name} (${format}) for ${b.customers[a.customer].first}`);
      continue;
    }
    const slots = await read<Json[]>('booking', b.id, '/appointments/slots', {
      article: articles.get(a.article)!, format, from: isoDay(plusDays(a.inDays)), to: isoDay(plusDays(a.inDays + 6)),
    });
    const slot = slots[(a.customer * 3) % Math.max(slots.length, 1)];
    if (!slot) {
      say(`  (no free slot for ${service.name} around day ${a.inDays}: left out)`);
      continue;
    }
    try {
      await write('POST', 'booking', b.id, '/appointments', {
        body: { article: articles.get(a.article), format, start: slot.start, participant: customers[a.customer], people: 1,
          venue: format === 'GYM' ? venues.get(b.venues[0].key) : null },
      });
      appointments++;
    } catch (failure) {
      say(`  (an appointment left out: ${failure instanceof ServiceError ? JSON.stringify(failure.body) : String(failure)})`);
    }
  }
  say(`  ${b.venues.length} venues, ${instructors.size} instructors, ${articles.size} articles, ${sessions.length} sessions, `
    + `${customers.length} customers, ${bookings} bookings, ${appointments} appointments`);
  return accountsOfCustomers;
}

// ---- the commands -------------------------------------------------------------------------------------------------

async function add(z: Zitadel, b: Business, reset: boolean): Promise<void> {
  say(`${b.id} (${b.name})`);
  await register(b);
  const accounts = await signIn(z, b);
  if (reset) await clear(b);
  else if (await hasContent(b)) {
    say('  has its content already: reset replaces it');
    return;
  }
  const customers = await fill(b, accounts);
  // the customers' accounts, linked to their participant
  if (customers.size > 0) await signIn(z, b, customers);
}

async function remove(z: Zitadel, b: Business): Promise<void> {
  say(`${b.id} (${b.name})`);
  const existing = await readOptional<Json>('tenant', b.id, `/tenants/${seg(b.id)}`);
  if (existing && existing.demo !== true) throw new Error(`${b.id} is not a demo business: left as it is`);
  if (existing) await clear(b);
  await signOut(z, b);
  if (existing) await write('DELETE', 'tenant', b.id, `/tenants/${seg(b.id)}`);
  say(existing ? '  removed' : '  not registered; its accounts and roles removed');
}

async function list(): Promise<void> {
  for (const slug of allSlugs()) {
    const t = await readOptional<Json>('tenant', slug, `/tenants/${seg(slug)}`);
    const state = !t ? 'not registered' : t.demo === true ? `${t.status}, ${[...new Set((t.hosts ?? []).map((h: Json) => h.host))].join(' ')}` : 'NOT A DEMO (taken by a real business)';
    say(`${slug.padEnd(22)} ${state}`);
  }
}

function extraHosts(slugs: string[]): void {
  if (!domain) return;
  const by = (portal: string) => slugs.flatMap((s) => hostsOf(s).filter((h) => h.portal === portal).map((h) => h.host)).join(',');
  say('\nTheir hosts, for DNS and the portals\' extra hosts (deploy/PLAYBOOK.md, section 11):');
  say(`  PTA_WWW_EXTRA_HOSTS     ${by('WWW')}`);
  say(`  PTA_OFFICE_EXTRA_HOSTS  ${by('BACKOFFICE')}`);
  say(`  PTA_COACH_EXTRA_HOSTS   ${by('WORKSPACE')}`);
}

async function main(): Promise<void> {
  const args = process.argv.slice(2);
  dry = args.includes('--dry-run');
  const [command, ...rest] = args.filter((a) => !a.startsWith('--'));
  if (command === 'list') return list();
  if (!['add', 'reset', 'remove'].includes(command) || rest.length === 0) {
    throw new Error('usage: demo.ts <add|reset|remove> <slug ...|all> [--dry-run], or demo.ts list');
  }
  const slugs = rest.includes('all') ? allSlugs() : rest;
  const businesses = slugs.map(load);
  const z = zitadelFromEnv();
  if (dry) say('(dry run: nothing is changed)');
  for (const b of businesses) {
    if (command === 'remove') await remove(z, b);
    else await add(z, b, command === 'reset');
  }
  if (command !== 'remove') {
    extraHosts(slugs);
    say(`\nThe accounts' e-mails and passwords: ${PASSWORDS}`);
  }
}

main().catch((failure) => {
  const body = failure instanceof ServiceError ? ` ${JSON.stringify(failure.body)}` : '';
  console.error(`demo: ${failure instanceof Error ? failure.message : String(failure)}${body}`);
  process.exit(1);
});
