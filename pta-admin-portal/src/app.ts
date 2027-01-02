import express, { type NextFunction, type Request, type Response } from 'express';
import {
  apiEnd,
  displayName,
  optionalDate,
  portalApp,
  problem,
  problems,
  requireRequestHeader,
  Service,
  SignIn,
  spa,
  ZitadelApi,
} from '@pta/portal-kit';
import { Businesses, MAX_FILE, type SignInService } from './businesses.ts';
import { type Config, originOf } from './config.ts';
import { refused, relayed } from './refusals.ts';
import { ZitadelAdmin } from './zitadel.ts';

/** The platform's operator: the platform role every API call but {@code /api/me} requires. */
export const OPERATOR = 'operator';
const SLUG = /^[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?$/;

/**
 * The operator's console: everything behind sign-in; the API for the platform's operator only. Its businesses are
 * pta-tenant's registrations and their roles at Zitadel; its fees pta-invoicing's.
 *
 * @param played the identity provider, for the scenarios; none: Zitadel
 */
export function createApp(config: Config, played?: SignInService) {
  const app = portalApp(config.behindProxy);
  const signIn = new SignIn({
    issuer: config.oidcUrl,
    clientId: config.clientId,
    clientSecret: config.clientSecret,
    sessionSecret: config.sessionSecret,
    secureCookies: config.secureCookies,
    secondFactor: config.secondFactor,
  });
  const tenants = new Service('pta-tenant', config.tenantUrl, 7000);
  const invoicing = new Service('pta-invoicing', config.invoicingUrl, 12_000);
  const zitadel = played ?? new ZitadelAdmin(new ZitadelApi(config.oidcUrl, config.zitadel.clientId, config.zitadel.clientSecret),
    config.zitadel.projectId);
  const businesses = new Businesses(tenants, zitadel, new Service('pta-customer', config.customerUrl, 12_000), (host, portal) => originOf(config.portalOrigin, host, portal));

  signIn.routes(app);
  app.get('/second-factor', signIn.secondFactorPage('CONSOLE', () => undefined));
  app.use(signIn.required());

  const api = express.Router();
  api.use(express.json({ limit: '1mb' }));

  /** Who is signed in: someone who is not the platform's operator is told they have no access. */
  api.get('/me', async (req, res) => {
    const user = (await signIn.user(req, res))!;
    res.json({
      name: displayName(user),
      operator: user.roles.includes(OPERATOR),
      languages: config.languages,
      defaultLanguage: config.languages.includes(config.defaultLanguage) ? config.defaultLanguage : config.languages[0],
    });
  });

  api.use(async (req: Request, res: Response, next: NextFunction) => {
    const user = await signIn.user(req, res);
    next(user?.roles.includes(OPERATOR) ? undefined : problem(403, 'For the platform operator only.'));
  });
  api.use(requireRequestHeader);

  api.get('/businesses', async (_req, res) => {
    res.json(await businesses.all());
  });
  api.get('/businesses/:id', async (req, res) => {
    res.json(await businesses.one(slug(req.params.id)));
  });
  /** Registers a new business: its slug, for good, is nobody else's; its sign-in follows. */
  api.post('/businesses', async (req, res) => {
    res.status(201).json(await businesses.register(slug(String(req.body?.id ?? '')), req.body));
  });
  /** Changes a business; its sign-in follows. */
  api.put('/businesses/:id', async (req, res) => {
    res.json(await businesses.save(slug(req.params.id), req.body));
  });
  /** Its owners are the operator's to name; its coaches and staff the owners', in their back office. */
  api.post('/businesses/:id/owners', async (req, res) => {
    res.status(201).json(await businesses.addOwner(slug(req.params.id), req.body));
  });
  api.delete('/businesses/:id/owners/:user', async (req, res) => {
    res.json(await businesses.removeOwner(slug(req.params.id), req.params.user));
  });
  api.post('/businesses/:id/owners/:user/invitation', async (req, res) => {
    await businesses.inviteOwner(slug(req.params.id), req.params.user);
    res.status(204).end();
  });

  /** Whoever works there lost their phone: the owners', and that of who works for several businesses, is the operator's to reset. */
  api.delete('/businesses/:id/people/:user/second-factor', async (req, res) => {
    res.json(await businesses.resetSecondFactor(slug(req.params.id), req.params.user, (await signIn.user(req, res))?.sub));
  });

  /** The files of a business's brand: its portals serve them at /brand/{name} (logo, banners, favicon, colours, wording). */
  api.get('/businesses/:id/files', async (req, res) => {
    res.json(await businesses.files(slug(req.params.id)));
  });
  /** A brand file, to look at in the console: served inert (an SVG runs no script here). */
  api.get('/businesses/:id/files/:name', async (req, res) => {
    const file = await businesses.file(slug(req.params.id), req.params.name);
    res.set({
      'Content-Type': file.contentType,
      'Cache-Control': 'no-store',
      'X-Content-Type-Options': 'nosniff',
      'Content-Security-Policy': "default-src 'none'; img-src 'self' data:; style-src 'unsafe-inline'; sandbox",
    }).send(file.data);
  });
  /** Adds or replaces a brand file: the raw bytes, its type from its name. */
  api.put('/businesses/:id/files/:name', express.raw({ type: () => true, limit: MAX_FILE }), async (req, res) => {
    res.json(await businesses.saveFile(slug(req.params.id), req.params.name, req.body));
  });
  api.delete('/businesses/:id/files/:name', async (req, res) => {
    await businesses.removeFile(slug(req.params.id), req.params.name);
    res.status(204).end();
  });

  /** What the businesses took online from {@code from} to {@code to} (this month so far by default), and the fees. */
  api.get('/fees', async (req, res) => {
    const from = optionalDate(req.query.from);
    const to = optionalDate(req.query.to);
    if (from && to && to < from) throw refused('PeriodInvalid');
    const fees = await invoicing.get('/platform/fees', { query: { from, to } })
      .catch(relayed('PaymentsUnavailable'));
    const names = new Map<string, string>();
    try {
      for (const t of await tenants.get<{ id: string; name: string }[]>('/tenants')) {
        if (!names.has(t.id)) names.set(t.id, t.name);
      }
    } catch {
      // the slugs then
    }
    res.json({
      from: fees.from,
      to: fees.to,
      businesses: (fees.businesses ?? []).map((b: Record<string, any>) => ({
        business: b.business,
        name: names.get(b.business) ?? b.business,
        currency: b.currency,
        payments: b.payments,
        amount: b.amount,
        fees: b.fees,
        refunded: b.refunded,
        feesBack: b.feesBack,
        netFees: b.fees - b.feesBack,
      })),
    });
  });

  apiEnd(api);
  app.use('/api', api);
  spa(app, { dist: config.dist, devServer: config.devServer });
  app.use(problems);
  return { app, signIn };
}

function slug(id: string): string {
  if (!SLUG.test(id)) throw refused('SlugInvalid');
  return id;
}
