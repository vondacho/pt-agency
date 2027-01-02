import type { Express, Request } from 'express';
import type { PortalConfig } from './config.ts';
import { portalApp } from './portal.ts';
import { Service } from './services.ts';
import { SignIn } from './signin.ts';
import { type Business, businessOfRequest, TenantRegistry, TenantResolver } from './tenant.ts';

export interface BusinessPortal {
  app: Express;
  signIn: SignIn;
  registry: TenantRegistry;
  resolver: TenantResolver;
  /** the request's business as pta-tenant registers it; undefined when the portal serves a fixed one (PTA_TENANT) */
  business(req: Request): Promise<Business | undefined>;
}

/**
 * A portal of one business at a time: the host it is reached at names the business (unless one is fixed), whose pages
 * the sign-in shows (it comes back to that host) and the services are called for. With {@code signInEverywhere}, every
 * path but /login and /logout requires sign-in (the staff portals); the customer site is public.
 */
export function businessPortal(config: PortalConfig, portal: string, signInEverywhere: boolean): BusinessPortal {
  const app = portalApp(config.behindProxy);
  const registry = new TenantRegistry(new Service('pta-tenant', config.tenantUrl, 7000));
  const resolver = new TenantResolver(registry, portal, config.tenant);
  const signIn = new SignIn({
    issuer: config.oidcUrl,
    clientId: config.clientId,
    clientSecret: config.clientSecret,
    sessionSecret: config.sessionSecret,
    secureCookies: config.secureCookies,
    secondFactor: config.secondFactor,
  });
  app.use(businessOfRequest(resolver));
  signIn.routes(app);
  app.get('/second-factor', signIn.secondFactorPage(portal, (req) => req.pta.tenant));
  if (signInEverywhere) app.use(signIn.required());
  return {
    app,
    signIn,
    registry,
    resolver,
    business: async (req) => req.pta?.business,
  };
}
