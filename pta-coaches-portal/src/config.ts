import { env, type PortalConfig, portalConfig } from '@pta/portal-kit';

/** The coach workspace's settings, from the environment; in development, the dev stack's. */
export interface Config extends PortalConfig {
  bookingUrl: string;
  customerUrl: string;
  trainingUrl: string;
}

export function config(): Config {
  return {
    ...portalConfig({ devPort: 8087, devManagementPort: 9007, clientId: 'pta-workspace', devClientSecret: 'gYk2Wq7rP3vN8sLxT5dZ1cH6mB4fJ9aE' }),
    bookingUrl: env('PTA_BOOKING_URL', 'http://localhost:8080')!,
    customerUrl: env('PTA_CUSTOMER_URL', 'http://localhost:8082')!,
    trainingUrl: env('PTA_TRAINING_URL', 'http://localhost:8089')!,
  };
}
