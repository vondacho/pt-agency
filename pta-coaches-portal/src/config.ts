import { env, type MapSettings, mapSettings, type PortalConfig, portalConfig } from '@pta/portal-kit';

/** The coach workspace's settings, from the environment; in development, the dev stack's. */
export interface Config extends PortalConfig {
  bookingUrl: string;
  customerUrl: string;
  trainingUrl: string;
  shoppingUrl: string;
  invoicingUrl: string;
  /** the portal's own address, when the business's host is not registered (a fixed business) */
  publicUrl?: string;
  /** what the venues' maps are drawn with */
  map: MapSettings;
}

export function config(): Config {
  return {
    ...portalConfig({ name: 'pta-coaches-portal', devPort: 8087, devManagementPort: 9007 }),
    bookingUrl: env('PTA_BOOKING_URL', 'http://localhost:8080')!,
    customerUrl: env('PTA_CUSTOMER_URL', 'http://localhost:8082')!,
    trainingUrl: env('PTA_TRAINING_URL', 'http://localhost:8089')!,
    shoppingUrl: env('PTA_SHOPPING_URL', 'http://localhost:8083')!,
    invoicingUrl: env('PTA_INVOICING_URL', 'http://localhost:8084')!,
    publicUrl: env('PTA_COACHES_PUBLIC_URL', process.env.NODE_ENV === 'production' ? undefined : 'http://localhost:8087'),
    map: mapSettings(),
  };
}
