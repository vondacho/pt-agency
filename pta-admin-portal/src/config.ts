import { env, type PortalConfig, portalConfig, required } from '@pta/portal-kit';

/** The ports of the portals in development; in production each is reached at https://{host}. */
const DEV_PORTS: Record<string, number> = { WWW: 8081, BACKOFFICE: 8085, WORKSPACE: 8087 };

/** The console's settings, from the environment; in development, the dev stack's. */
export interface Config extends PortalConfig {
  invoicingUrl: string;
  customerUrl: string;
  /** the address of a business's portal: {@code {host}} replaced by its host, {@code {port}} by the portal's dev port */
  portalOrigin: string;
  /** the machine user the console runs the businesses' sign-in with (Zitadel's API, ORG_OWNER) */
  zitadel: { clientId: string; clientSecret: string; projectId: string };
}

export function config(): Config {
  const production = process.env.NODE_ENV === 'production';
  return {
    ...portalConfig({ name: 'pta-admin-portal', devPort: 8088, devManagementPort: 9008 }),
    invoicingUrl: env('PTA_INVOICING_URL', 'http://localhost:8084')!,
    customerUrl: env('PTA_CUSTOMER_URL', 'http://localhost:8082')!,
    portalOrigin: env('PTA_PORTAL_ORIGIN', production ? 'https://{host}' : 'http://{host}:{port}')!,
    // in development, what scripts/dev-all.sh got from the Zitadel setup
    zitadel: {
      clientId: env('PTA_CONSOLE_SA_CLIENT_ID', 'pta-console-sa')!,
      clientSecret: required('PTA_CONSOLE_SA_CLIENT_SECRET', ''),
      projectId: required('PTA_ZITADEL_PROJECT_ID', ''),
    },
  };
}

/** The address a portal of a business is reached at, from its host. */
export function originOf(template: string, host: string, portal: string): string {
  return template.replace('{host}', host).replace('{port}', String(DEV_PORTS[portal] ?? 80));
}
