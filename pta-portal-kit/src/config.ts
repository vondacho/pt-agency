import { csv, env, required } from './portal.ts';

/** What every portal is set with, from the environment; in development, the dev stack's. */
export interface PortalConfig {
  port: number;
  managementPort: number;
  /** behind a reverse proxy: its X-Forwarded-* headers give the scheme and host */
  behindProxy: boolean;
  /** the realm's URL, e.g. https://auth.example.ch/realms/pta */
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

export interface PortalDefaults {
  /** the port in development (8080 in production) */
  devPort: number;
  /** the health checks' port in development (9000 in production) */
  devManagementPort: number;
  clientId: string;
  /** the development realm's client secret (pta-auth/realm/dev): test credentials only */
  devClientSecret: string;
}

export function portalConfig(defaults: PortalDefaults): PortalConfig {
  const production = process.env.NODE_ENV === 'production';
  return {
    port: Number(env('PORT', production ? '8080' : String(defaults.devPort))),
    managementPort: Number(env('PTA_MANAGEMENT_PORT', production ? '9000' : String(defaults.devManagementPort))),
    behindProxy: env('PTA_BEHIND_PROXY') === 'true',
    oidcUrl: required('PTA_OIDC_URL', 'http://localhost:8180/realms/pta'),
    clientId: env('PTA_OIDC_CLIENT_ID', defaults.clientId)!,
    clientSecret: required('PTA_OIDC_SECRET', defaults.devClientSecret),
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

/** A test portal's settings: the services at {@code url}, the given business fixed. */
export function testConfig(url: string, overrides: Partial<PortalConfig> = {}): PortalConfig {
  return {
    port: 0, managementPort: 0, behindProxy: false,
    oidcUrl: `${url}/realms/pta`, clientId: 'pta-test', clientSecret: 'test-only', secureCookies: false,
    tenantUrl: url, languages: ['fr', 'en', 'de', 'es', 'pt'], defaultLanguage: 'en',
    dist: 'webui/dist/webui/browser',
    ...overrides,
  };
}
