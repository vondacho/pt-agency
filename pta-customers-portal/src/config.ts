import { readFileSync } from 'node:fs';
import path from 'node:path';
import { csv, env, type PortalConfig, portalConfig, required } from '@pta/portal-kit';

/**
 * The brand of a site serving one business it does not find in pta-tenant (PTA_TENANT, unregistered): its name, texts,
 * contact, languages and files, from {@code PTA_BRAND_*}. A site serving the business of its host takes its brand from
 * pta-tenant instead.
 */
export interface BrandSettings {
  name: string;
  /** the header's tagline per language; a missing language keeps the site's own words */
  tagline: Record<string, string>;
  subline: Record<string, string>;
  /** the prices' currency (ISO) */
  currency: string;
  /** how long each of several banners stays, in seconds */
  bannerSeconds: number;
  /** the part of each banner kept in view (CSS background-position), in their order */
  bannerPositions: string[];
  defaultLanguage: string;
  languages: string[];
  contact: { place?: string; address?: string; email?: string; phone?: string };
  /** footer links, label → URL */
  links: Record<string, string>;
  /** a folder of the site's own brand files (logo, banners, favicon, theme.css, messages.json) */
  assetsDir?: string;
}

/** The customer site's settings, from the environment; in development, the dev stack's. */
export interface Config extends PortalConfig {
  bookingUrl: string;
  customerUrl: string;
  shoppingUrl: string;
  invoicingUrl: string;
  trainingUrl: string;
  /** where customers reach the site when it serves a fixed business (Stripe sends them back there) */
  publicUrl?: string;
  /** the business whose accounts were linked by customer_id before the platform */
  legacyTenant?: string;
  /** the client that links accounts to their participant (Keycloak's admin API) */
  registration: { realmUrl: string; clientId: string; clientSecret: string };
  brand: BrandSettings;
}

/**
 * A Java properties file's entries (UTF-8, as Quarkus reads them): comments, `=`, `:` or blank separators, line
 * continuations and escapes (\\n, \\t, \\uXXXX).
 */
export function parseProperties(text: string): Record<string, string> {
  const entries: Record<string, string> = {};
  const lines = text.split(/\r?\n/);
  for (let i = 0; i < lines.length; i++) {
    let line = lines[i].replace(/^\s+/, '');
    if (!line || line.startsWith('#') || line.startsWith('!')) continue;
    // an odd number of backslashes at the end continues the line
    while (/(^|[^\\])(\\\\)*\\$/.test(line) && i + 1 < lines.length) line = line.slice(0, -1) + lines[++i].replace(/^\s+/, '');
    let at = 0;
    while (at < line.length && !/[=:\s]/.test(line[at])) at += line[at] === '\\' ? 2 : 1;
    const key = unescape(line.slice(0, at));
    let rest = line.slice(at).replace(/^\s*/, '');
    if (rest.startsWith('=') || rest.startsWith(':')) rest = rest.slice(1).replace(/^\s*/, '');
    entries[key] = unescape(rest);
  }
  return entries;
}

function unescape(value: string): string {
  return value.replace(/\\(u[0-9a-fA-F]{4}|.)/g, (_m, c: string) => {
    if (c.length === 5) return String.fromCharCode(parseInt(c.slice(1), 16));
    return ({ n: '\n', t: '\t', r: '\r', f: '\f' } as Record<string, string>)[c] ?? c;
  });
}

/**
 * {@code pta.brand.*} properties as {@code PTA_BRAND_*} names: {@code pta.brand.contact.address} is
 * {@code PTA_BRAND_CONTACT_ADDRESS}; a language or a link label keeps its case ({@code pta.brand.links.Instagram} is
 * {@code PTA_BRAND_LINKS_Instagram}).
 */
export function brandVariables(properties: Record<string, string>): Record<string, string> {
  const variables: Record<string, string> = {};
  for (const [key, value] of Object.entries(properties)) {
    if (!key.startsWith('pta.brand.')) continue;
    const [first, ...rest] = key.substring('pta.brand.'.length).split('.');
    const keepCase = ['tagline', 'subline', 'links'].includes(first) && rest.length > 0;
    const name = keepCase ? `${first.toUpperCase()}_${rest.join('.')}` : [first, ...rest].join('_').replaceAll('-', '_').toUpperCase();
    variables[`PTA_BRAND_${name}`] = value;
  }
  return variables;
}

/**
 * The brand of a site serving one business, from {@code PTA_BRAND_*} variables over the {@code pta.brand.*} of an
 * instance's properties file ({@code PTA_BRAND_PROPERTIES}, e.g. instances/luisa-castaneda/application.properties). A
 * setting left empty in the file removes the built-in one (e.g. its contact address).
 */
export function brandSettings(environment: NodeJS.ProcessEnv = process.env): BrandSettings {
  const file = environment.PTA_BRAND_PROPERTIES?.trim();
  const settings: Record<string, string> = file ? brandVariables(parseProperties(readFileSync(file, 'utf8'))) : {};
  for (const [name, value] of Object.entries(environment)) {
    if (name.startsWith('PTA_BRAND_') && value?.trim()) settings[name] = value;
  }
  const get = (name: string, fallback?: string) => (name in settings ? settings[name].trim() || undefined : fallback);
  const byKey = (prefix: string, lower: boolean) => {
    const found: Record<string, string> = {};
    for (const [name, value] of Object.entries(settings)) {
      if (name.startsWith(prefix) && value.trim()) found[lower ? name.substring(prefix.length).toLowerCase() : name.substring(prefix.length)] = value.trim();
    }
    return found;
  };
  return {
    name: get('PTA_BRAND_NAME', 'PT Agency')!,
    tagline: byKey('PTA_BRAND_TAGLINE_', true),
    subline: byKey('PTA_BRAND_SUBLINE_', true),
    currency: get('PTA_BRAND_CURRENCY', 'CHF')!,
    bannerSeconds: Number(get('PTA_BRAND_BANNER_SECONDS', '6')),
    bannerPositions: csv(get('PTA_BRAND_BANNER_POSITIONS')),
    defaultLanguage: get('PTA_BRAND_DEFAULT_LANGUAGE', 'en')!,
    languages: csv(get('PTA_BRAND_LANGUAGES', 'fr,en,es,pt,de')),
    contact: {
      place: get('PTA_BRAND_CONTACT_PLACE', 'PT Agency studio'),
      // a variable writes its line breaks \n
      address: get('PTA_BRAND_CONTACT_ADDRESS', 'Rue du Lac 12\n1003 Lausanne')?.replaceAll('\\n', '\n'),
      email: get('PTA_BRAND_CONTACT_EMAIL'),
      phone: get('PTA_BRAND_CONTACT_PHONE'),
    },
    links: byKey('PTA_BRAND_LINKS_', false),
    // relative to the properties file's folder when given there
    assetsDir: settings.PTA_BRAND_ASSETS_DIR?.trim() && file && !environment.PTA_BRAND_ASSETS_DIR?.trim()
      ? path.resolve(path.dirname(file), settings.PTA_BRAND_ASSETS_DIR.trim()) : get('PTA_BRAND_ASSETS_DIR'),
  };
}

export function config(): Config {
  const base = portalConfig({ devPort: 8081, devManagementPort: 9001, clientId: 'pta-www', devClientSecret: 'LVHXxYfVAv67jHYXHmtaI5nIROxoIHBS' });
  return {
    ...base,
    bookingUrl: env('PTA_BOOKING_URL', 'http://localhost:8080')!,
    customerUrl: env('PTA_CUSTOMER_URL', 'http://localhost:8082')!,
    shoppingUrl: env('PTA_SHOPPING_URL', 'http://localhost:8083')!,
    invoicingUrl: env('PTA_INVOICING_URL', 'http://localhost:8084')!,
    trainingUrl: env('PTA_TRAINING_URL', 'http://localhost:8089')!,
    publicUrl: env('PTA_WWW_PUBLIC_URL', process.env.NODE_ENV === 'production' ? undefined : 'http://localhost:8081'),
    legacyTenant: env('PTA_TENANT_LEGACY'),
    registration: {
      realmUrl: env('PTA_REGISTRATION_REALM_URL', base.oidcUrl)!,
      clientId: env('PTA_REGISTRATION_CLIENT_ID', 'pta-registration')!,
      clientSecret: required('PTA_REGISTRATION_CLIENT_SECRET', 'qaigd70x7bBEgO6Uau7ArdcSnPduzMbM'),
    },
    brand: brandSettings(),
  };
}
