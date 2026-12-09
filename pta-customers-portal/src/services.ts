import type { Request } from 'express';
import { type CallOptions, Service, tenantOf } from '@pta/portal-kit';
import type { Config } from './config.ts';

/** The services the site calls, each in the request's business. */
export class Services {
  readonly booking: Service;
  readonly customer: Service;
  readonly shopping: Service;
  readonly invoicing: Service;
  readonly training: Service;

  constructor(config: Config) {
    this.booking = new Service('pta-booking', config.bookingUrl, 7000);
    this.customer = new Service('pta-customer', config.customerUrl, 7000);
    this.shopping = new Service('pta-shopping', config.shoppingUrl, 7000);
    this.invoicing = new Service('pta-invoicing', config.invoicingUrl, 17_000);
    this.training = new Service('pta-training', config.trainingUrl, 7000);
  }

  /** A call's options in the request's business. */
  of(req: Request, more: Omit<CallOptions, 'tenant'> = {}): CallOptions {
    return { ...more, tenant: tenantOf(req) };
  }
}
