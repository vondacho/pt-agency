import type { Request } from 'express';
import { Service, tenantOf } from '@pta/portal-kit';
import type { Config } from './config.ts';

/** The services the back office calls, each in the request's business. */
export class Services {
  readonly booking: Service;
  readonly customer: Service;
  readonly shopping: Service;
  readonly invoicing: Service;
  readonly training: Service;
  readonly tenant: Service;

  constructor(config: Config) {
    this.booking = new Service('pta-booking', config.bookingUrl, 7000);
    this.customer = new Service('pta-customer', config.customerUrl, 7000);
    this.shopping = new Service('pta-shopping', config.shoppingUrl, 7000);
    this.invoicing = new Service('pta-invoicing', config.invoicingUrl, 12_000);
    this.training = new Service('pta-training', config.trainingUrl, 7000);
    this.tenant = new Service('pta-tenant', config.tenantUrl, 7000);
  }
}

export type Json = Record<string, any>;

/** The options of a call in the request's business. */
export function inBusiness(req: Request, more: Omit<Parameters<Service['get']>[1] & object, 'tenant'> = {}) {
  return { ...more, tenant: tenantOf(req) };
}

/** Article id → name; empty when pta-shopping cannot answer, so that the lists stay available. */
export async function articleNames(services: Services, req: Request): Promise<Map<string, string>> {
  const names = new Map<string, string>();
  try {
    for (const a of await services.shopping.get<Json[]>('/articles', inBusiness(req))) {
      const id = a?.id?.id;
      if (id != null && a.name != null && !names.has(id)) names.set(id, a.name.content);
    }
  } catch {
    // the names then missing
  }
  return names;
}

export function compare(a: string, b: string): number {
  return a < b ? -1 : a > b ? 1 : 0;
}

/** Case-insensitive order, as Java's String.CASE_INSENSITIVE_ORDER. */
export function compareIgnoringCase(a: string, b: string): number {
  return compare(a.toUpperCase().toLowerCase(), b.toUpperCase().toLowerCase());
}
