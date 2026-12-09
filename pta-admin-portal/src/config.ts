import { env, type PortalConfig, portalConfig } from '@pta/portal-kit';

/** The console's settings, from the environment; in development, the dev stack's. */
export interface Config extends PortalConfig {
  invoicingUrl: string;
  /** the address of a business's customer site, {@code {host}} replaced by its host */
  customerSite: string;
}

export function config(): Config {
  const production = process.env.NODE_ENV === 'production';
  return {
    ...portalConfig({ devPort: 8088, devManagementPort: 9008, clientId: 'pta-console', devClientSecret: 'ndwNpBfpw3In8mM6uGdbrSKUC8dGZm1O' }),
    invoicingUrl: env('PTA_INVOICING_URL', 'http://localhost:8084')!,
    customerSite: env('PTA_CUSTOMER_SITE', production ? 'https://{host}' : 'http://{host}:8081')!,
  };
}
