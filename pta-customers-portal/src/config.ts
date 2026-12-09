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

/** {@code PREFIX_KEY=value} variables as a map of KEY (as written, its case kept) → value. */
function byKey(prefix: string, lower: boolean): Record<string, string> {
  const found: Record<string, string> = {};
  for (const [name, value] of Object.entries(process.env)) {
    if (name.startsWith(prefix) && value) {
      const key = name.substring(prefix.length);
      found[lower ? key.toLowerCase() : key] = value;
    }
  }
  return found;
}

export function brandSettings(): BrandSettings {
  return {
    name: env('PTA_BRAND_NAME', 'PT Agency')!,
    tagline: byKey('PTA_BRAND_TAGLINE_', true),
    subline: byKey('PTA_BRAND_SUBLINE_', true),
    currency: env('PTA_BRAND_CURRENCY', 'CHF')!,
    bannerSeconds: Number(env('PTA_BRAND_BANNER_SECONDS', '6')),
    bannerPositions: csv(env('PTA_BRAND_BANNER_POSITIONS')),
    defaultLanguage: env('PTA_BRAND_DEFAULT_LANGUAGE', 'en')!,
    languages: csv(env('PTA_BRAND_LANGUAGES', 'fr,en,es,pt,de')),
    contact: {
      place: env('PTA_BRAND_CONTACT_PLACE', 'PT Agency studio'),
      address: env('PTA_BRAND_CONTACT_ADDRESS', 'Rue du Lac 12\\n1003 Lausanne')?.replaceAll('\\n', '\n'),
      email: env('PTA_BRAND_CONTACT_EMAIL'),
      phone: env('PTA_BRAND_CONTACT_PHONE'),
    },
    links: byKey('PTA_BRAND_LINKS_', false),
    assetsDir: env('PTA_BRAND_ASSETS_DIR'),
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
