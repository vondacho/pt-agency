import { env, type MapSettings, mapSettings, type PortalConfig, portalConfig } from '@pta/portal-kit';

/** The back office's settings, from the environment; in development, the dev stack's. */
export interface Config extends PortalConfig {
  bookingUrl: string;
  customerUrl: string;
  shoppingUrl: string;
  invoicingUrl: string;
  trainingUrl: string;
  map: MapSettings;
  /** where addresses are looked up, a Nominatim search address (with the provider's key if it needs one); none: no search */
  geocoderUrl?: string;
  /** where the staff reaches the back office when it serves a fixed business (Stripe sends them back there) */
  publicUrl?: string;
}

export function config(): Config {
  return {
    ...portalConfig({ devPort: 8085, devManagementPort: 9005 }),
    bookingUrl: env('PTA_BOOKING_URL', 'http://localhost:8080')!,
    customerUrl: env('PTA_CUSTOMER_URL', 'http://localhost:8082')!,
    shoppingUrl: env('PTA_SHOPPING_URL', 'http://localhost:8083')!,
    invoicingUrl: env('PTA_INVOICING_URL', 'http://localhost:8084')!,
    trainingUrl: env('PTA_TRAINING_URL', 'http://localhost:8089')!,
    map: mapSettings(),
    geocoderUrl: env('PTA_GEOCODER_URL', process.env.NODE_ENV === 'production' ? undefined : 'https://nominatim.openstreetmap.org/search'),
    publicUrl: env('PTA_BACKOFFICE_PUBLIC_URL', process.env.NODE_ENV === 'production' ? undefined : 'http://localhost:8085'),
  };
}
