import { csv, env, required } from './portal.ts';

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
  /** the map server's tiles, as Leaflet names them ({z}, {x}, {y}…); none: no map */
  tiles?: string;
  /** who made the map, shown on it (HTML) */
  attribution: string;
}

/**
 * The map server, OpenStreetMap's own in development only: it is run on donations, for light use and without a
 * guarantee (https://operations.osmfoundation.org/policies/tiles/). In production, a provider's or none.
 */
export function mapSettings(): MapSettings {
  return {
    tiles: env('PTA_MAP_TILES_URL', process.env.NODE_ENV === 'production' ? undefined : 'https://tile.openstreetmap.org/{z}/{x}/{y}.png'),
    attribution: env('PTA_MAP_ATTRIBUTION',
      '&copy; <a href="https://www.openstreetmap.org/copyright" target="_blank" rel="noopener">OpenStreetMap</a> contributors')!,
  };
}

export interface PortalDefaults {
  /** the port in development (8080 in production) */
  devPort: number;
  /** the health checks' port in development (9000 in production) */
  devManagementPort: number;
}

export function portalConfig(defaults: PortalDefaults): PortalConfig {
  const production = process.env.NODE_ENV === 'production';
  return {
    port: Number(env('PORT', production ? '8080' : String(defaults.devPort))),
    managementPort: Number(env('PTA_MANAGEMENT_PORT', production ? '9000' : String(defaults.devManagementPort))),
    behindProxy: env('PTA_BEHIND_PROXY') === 'true',
    oidcUrl: required('PTA_OIDC_URL', 'http://localhost:8180'),
    clientId: client('PTA_OIDC_CLIENT_ID'),
    clientSecret: client('PTA_OIDC_SECRET'),
    sessionSecret: env('PTA_SESSION_SECRET'),
    secureCookies: production,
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
