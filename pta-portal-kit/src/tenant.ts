import type { NextFunction, Request, RequestHandler, Response } from 'express';
import { log } from './log.ts';
import { isStatus, problem, Problem } from './problems.ts';
import { seg, Service } from './services.ts';

export interface Contact {
  place?: string | null;
  address?: string | null;
  email?: string | null;
  phone?: string | null;
}

export interface Brand {
  tagline?: Record<string, string> | null;
  subline?: Record<string, string> | null;
  defaultLanguage?: string | null;
  languages?: string[] | null;
  contact?: Contact | null;
  links?: Record<string, string> | null;
  bannerSeconds?: number | null;
  bannerPositions?: string[] | null;
}

/** A business of the platform, as pta-tenant registers it. */
export interface Tenant {
  id: string;
  name: string;
  status?: string | null;
  /** a demonstration one: it writes to nobody */
  demo?: boolean | null;
  currency?: string | null;
  offerings?: string[] | null;
  brand?: Brand | null;
}

/** A brand file; a picture's size when known. */
export interface Asset {
  name: string;
  contentType: string;
  size: number;
  width?: number | null;
  height?: number | null;
}

/** The business a host serves, with the names of its brand files. */
export interface Business {
  tenant: Tenant;
  assets: Asset[];
}

export function asset(business: Business, name: string): Asset | undefined {
  return business.assets.find((a) => a.name === name);
}

/** The platform's registry of businesses (pta-tenant): which one a portal serves at a host, its brand and files. */
export class TenantRegistry {
  constructor(readonly service: Service) {}

  /** ServiceError 404 when there is no such business. */
  tenant(id: string): Promise<Tenant> {
    return this.service.get(`/tenants/${seg(id)}`);
  }

  /** ServiceError 404 when no business's portal answers at the host. */
  byHost(host: string, portal: string): Promise<Tenant> {
    return this.service.get(`/tenants/by-host/${seg(host)}`, { query: { portal } });
  }

  assets(id: string): Promise<Asset[]> {
    return this.service.get(`/tenants/${seg(id)}/assets`);
  }

  asset(id: string, name: string) {
    return this.service.bytes(`/tenants/${seg(id)}/assets/${seg(name)}`);
  }
}

/** The host without its port, in lower case: only a port (digits) is dropped after a colon, as pta-tenant does. */
export function bare(host: string | undefined | null): string {
  if (!host) return '';
  const lower = host.trim().toLowerCase();
  const colon = lower.lastIndexOf(':');
  return colon > 0 && lower.indexOf(']') < colon && /^[0-9]{1,5}$/.test(lower.substring(colon + 1))
    ? lower.substring(0, colon) : lower;
}

const MAX_HOSTS = 1000;

/**
 * Which business a portal serves: either one, fixed ({@code PTA_TENANT}), or the one whose portal ({@code WWW},
 * {@code BACKOFFICE}, {@code WORKSPACE}) answers at the request's host, as pta-tenant registers it. A host's business is
 * kept {@code ttl} milliseconds (an unknown host too), so pta-tenant is asked about each host once a minute at most; a
 * failure is not kept.
 */
export class TenantResolver {
  private readonly cache = new Map<string, { business: Promise<Business | undefined>; expires: number }>();

  constructor(
    readonly registry: TenantRegistry,
    readonly portal: string,
    private readonly fixedTenant: string | undefined,
    readonly ttl = 60_000,
  ) {}

  /** The business served whatever the host; undefined: by host. */
  fixed(): string | undefined {
    const fixed = this.fixedTenant?.trim();
    return fixed ? fixed : undefined;
  }

  /** The business whose portal answers at the host (a port aside); undefined when none. */
  byHost(host: string | undefined): Promise<Business | undefined> {
    const key = bare(host);
    const now = Date.now();
    const cached = this.cache.get(key);
    if (cached && cached.expires > now) return cached.business;
    if (this.cache.size >= MAX_HOSTS) this.cache.clear();
    const entry = { business: this.lookup(key), expires: now + this.ttl };
    entry.business.catch(() => {
      if (this.cache.get(key) === entry) this.cache.delete(key);
    });
    this.cache.set(key, entry);
    return entry.business;
  }

  /** The business of the request: the fixed one (as registered, when pta-tenant knows it), else its host's. */
  async ofRequest(req: Request): Promise<Business | undefined> {
    const fixed = this.fixed();
    if (fixed) {
      const tenant = await this.registry.tenant(fixed);
      return { tenant, assets: await this.registry.assets(tenant.id) };
    }
    return this.byHost(req.hostname);
  }

  /** The slug of the business the request is for, none when the host has none or pta-tenant cannot tell. */
  async slugOf(req: Request): Promise<string | undefined> {
    const fixed = this.fixed();
    if (fixed) return fixed;
    try {
      return (await this.byHost(req.hostname))?.tenant.id;
    } catch {
      return undefined;
    }
  }

  forget(): void {
    this.cache.clear();
  }

  private async lookup(host: string): Promise<Business | undefined> {
    try {
      const tenant = await this.registry.byHost(host, this.portal);
      return { tenant, assets: await this.registry.assets(tenant.id) };
    } catch (failure) {
      if (isStatus(failure, 404)) return undefined;
      throw failure;
    }
  }
}

/** What a portal knows of the request: its business, where it was reached, who is signed in. */
export interface PortalContext {
  /** the business the request is for (its slug) */
  tenant?: string;
  /** the business as pta-tenant registers it; absent when the portal serves a fixed one */
  business?: Business;
  /** the address the portal was reached at, e.g. https://www.example.ch */
  origin?: string;
}

declare global {
  // eslint-disable-next-line @typescript-eslint/no-namespace
  namespace Express {
    interface Request {
      pta: PortalContext;
    }
  }
}

/** Where the request reached the portal: scheme and host (with the port), as the proxy tells when trusted. */
export function originOf(req: Request): string {
  return `${req.protocol}://${req.host}`;
}

/**
 * Every API request is served for a business: the fixed one, or the one whose portal answers at the request's host; a
 * host no business's portal answers at gets 404, a suspended business's portals 503.
 */
export function businessOfRequest(resolver: TenantResolver): RequestHandler {
  return async (req: Request, _res: Response, next: NextFunction) => {
    req.pta ??= {};
    const fixed = resolver.fixed();
    if (fixed) {
      req.pta.tenant = fixed;
      return next();
    }
    let business: Business | undefined;
    try {
      business = await resolver.byHost(req.hostname);
    } catch (failure) {
      log.warn(`pta-tenant unavailable: ${String(failure)}`);
      return next(problem(502, 'The registry of businesses is temporarily unavailable.'));
    }
    if (!business) return next(problem(404, `No business's portal at ${bare(req.hostname)}`));
    if (business.tenant.status === 'SUSPENDED') {
      return next(new Problem(503, `${business.tenant.name} is closed for the moment.`, 'BusinessSuspended'));
    }
    req.pta.tenant = business.tenant.id;
    req.pta.business = business;
    req.pta.origin = originOf(req);
    next();
  };
}

/** The request's business (its slug); a programming error when the middleware did not run. */
export function tenantOf(req: Request): string {
  const tenant = req.pta?.tenant;
  if (!tenant) throw new Error('no business for this request');
  return tenant;
}

/**
 * Where users reach the portal (e.g. for Stripe to send them back), without a trailing slash: the address of the
 * request, else the configured one.
 */
export function publicUrl(req: Request, configured: string | undefined): string {
  const url = req.pta?.origin ?? configured;
  if (!url) throw new Error('the portal public URL is not set');
  return url.replace(/\/+$/, '');
}

export interface Languages {
  languages: string[];
  defaultLanguage: string;
}

/**
 * The languages the portal speaks for the business: those of its brand in pta-tenant, else the configured ones (with
 * their default).
 */
export function languagesOf(business: Business | undefined, configured: string[], configuredDefault: string): Languages {
  const brand = business?.tenant.brand;
  const own = brand?.languages;
  if (own && own.length > 0) {
    const preferred = brand?.defaultLanguage && own.includes(brand.defaultLanguage) ? brand.defaultLanguage : own[0];
    return { languages: own, defaultLanguage: preferred };
  }
  return { languages: configured, defaultLanguage: configured.includes(configuredDefault) ? configuredDefault : configured[0] };
}
