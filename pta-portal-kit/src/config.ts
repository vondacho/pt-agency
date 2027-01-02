import { csv, env, required } from './portal.ts';
import { callsAs } from './services.ts';

/** What every portal is set with, from the environment; in development, the dev stack's. */
export interface PortalConfig {
  port: number;
  managementPort: number;
  /** behind a reverse proxy: its X-Forwarded-* headers give the scheme and host */
  behindProxy: boolean;
  /** the identity provider's URL (the issuer), e.g. https://auth.example.ch */
  oidcUrl: string;
  clientId: string;
  clientSecret: string;
  sessionSecret?: string;
  secureCookies: boolean;
  /** the portal of who works opens only with a second factor; the customers' site does not look at it */
  secondFactor?: boolean;
  /** the business the portal always serves (its slug); none: the one whose portal answers at the host */
  tenant?: string;
  tenantUrl: string;
  /** the languages the portal speaks when its business has none of its own */
  languages: string[];
  defaultLanguage: string;
  /** the Angular build, or in development its dev server */
  dist: string;
  devServer?: string;
}

/** What a portal's maps are drawn with, sent to its SPA (GET /api/map): nothing secret. */
export interface MapSettings {
  /** the map server's tiles, as Leaflet names them ({z}, {x}, {y}…) */
  tiles: string;
  /** who made the map, shown on it (HTML) */
  attribution: string;
  /** the countries the map covers (ISO, two letters): a venue elsewhere has none */
  countries: string[];
}

/** The map server: swisstopo's (GeoAdmin, free and without a key), of Switzerland and Liechtenstein, unless another is set. */
export function mapSettings(): MapSettings {
  return {
    tiles: env('PTA_MAP_TILES_URL', 'https://wmts.geo.admin.ch/1.0.0/ch.swisstopo.pixelkarte-farbe/default/current/3857/{z}/{x}/{y}.jpeg')!,
    attribution: env('PTA_MAP_ATTRIBUTION', '&copy; <a href="https://www.swisstopo.admin.ch" target="_blank" rel="noopener">swisstopo</a>')!,
    countries: csv(env('PTA_MAP_COUNTRIES', 'CH,LI')),
  };
}

export interface PortalDefaults {
  /** its name, as the services know it */
  name: string;
  /** the port in development (8080 in production) */
  devPort: number;
  /** the health checks' port in development (9000 in production) */
  devManagementPort: number;
}

export function portalConfig(defaults: PortalDefaults): PortalConfig {
  const production = process.env.NODE_ENV === 'production';
  callsAs(defaults.name, required('PTA_CALLER_KEY', ''));
  return {
    port: Number(env('PORT', production ? '8080' : String(defaults.devPort))),
    managementPort: Number(env('PTA_MANAGEMENT_PORT', production ? '9000' : String(defaults.devManagementPort))),
    behindProxy: env('PTA_BEHIND_PROXY') === 'true',
    oidcUrl: required('PTA_OIDC_URL', 'http://localhost:8180'),
    clientId: client('PTA_OIDC_CLIENT_ID'),
    clientSecret: client('PTA_OIDC_SECRET'),
    sessionSecret: env('PTA_SESSION_SECRET'),
    secureCookies: production,
    secondFactor: env('PTA_REQUIRE_MFA') === 'true',
    tenant: env('PTA_TENANT'),
    tenantUrl: env('PTA_TENANT_URL', 'http://localhost:8086')!,
    languages: csv(env('PTA_PORTAL_LANGUAGES', 'fr,en,de,es,pt')),
    defaultLanguage: env('PTA_PORTAL_DEFAULT_LANGUAGE', 'en')!,
    dist: env('PTA_WEBUI_DIST', 'webui/dist/webui/browser')!,
    devServer: env('PTA_DEV_SERVER'),
  };
}

/**
 * The portal's app at the identity provider: Zitadel makes its id and secret. In development, scripts/dev-all.sh sets
 * them from what the Zitadel setup wrote (pta-auth/target/zitadel.env).
 */
function client(name: string): string {
  const value = env(name);
  if (!value) throw new Error(`${name} is required (in development, start the portal with scripts/dev-all.sh)`);
  return value;
}

/** A test portal's settings: the services at {@code url}, the given business fixed. */
export function testConfig(url: string, overrides: Partial<PortalConfig> = {}): PortalConfig {
  return {
    port: 0, managementPort: 0, behindProxy: false,
    oidcUrl: url, clientId: 'pta-test', clientSecret: 'test-only', secureCookies: false,
    tenantUrl: url, languages: ['fr', 'en', 'de', 'es', 'pt'], defaultLanguage: 'en',
    dist: 'webui/dist/webui/browser',
    ...overrides,
  };
}
