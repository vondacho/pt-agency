import express, { type Request, type Response } from 'express';
import {
  apiEnd, brandFiles, businessPortal, displayName, Gifts, languagesOf, problem, problems, requireRequestHeader, Service, spa,
  tenantOf,
} from '@pta/portal-kit';
import { agendaRoutes } from './agenda.ts';
import { coachOf } from './coach.ts';
import type { Config } from './config.ts';
import { giftRoutes } from './gifts.ts';
import { invitationRoutes } from './invitations.ts';
import { trainingRoutes } from './training.ts';

/**
 * The coach's workspace: everything behind sign-in; the API for the business's coaches only (its role, from the
 * sign-in). Their agenda spans every business they coach for. The business is the host's, as pta-tenant registers it.
 */
export function createApp(config: Config) {
  const portal = businessPortal(config, 'WORKSPACE', true);
  const { app, signIn } = portal;
  const booking = new Service('pta-booking', config.bookingUrl, 7000);
  const customers = new Service('pta-customer', config.customerUrl, 7000);
  const training = new Service('pta-training', config.trainingUrl, 12_000);
  const shopping = new Service('pta-shopping', config.shoppingUrl, 7000);
  // opening a payment page asks Stripe
  const invoicing = new Service('pta-invoicing', config.invoicingUrl, 17_000);
  const coach = (req: Request, res: Response) => coachOf(req, res, signIn, portal, booking);

  app.get('/brand/:file', brandFiles(portal.resolver));

  const api = express.Router();
  api.use(express.json({ limit: '6mb' }));

  /** Who is signed in: someone who is not a coach, or not one of this business, is told so instead of getting errors. */
  api.get('/me', async (req, res) => {
    const user = (await signIn.user(req, res))!;
    const me = coach(req, res);
    const id = tenantOf(req);
    const registered = (await portal.business(req))?.tenant;
    const business = { id, name: registered?.name ?? id, offerings: registered?.offerings ?? null };
    const languages = languagesOf(await portal.business(req), config.languages, config.defaultLanguage);
    const isCoach = await me.coachesHere();
    let instructor = null;
    const businesses = [];
    // a coach, but of other businesses only; not told when it cannot be read
    const coachElsewhere = !isCoach && (await me.businesses().catch(() => [])).length > 0;
    if (isCoach) {
      for (const b of await me.businesses()) businesses.push(await me.business(b));
      const found = await me.instructor();
      instructor = found ? { id: found.id, name: found.name } : null;
    }
    res.json({
      name: displayName(user), coach: isCoach, coachElsewhere, business, instructor, businesses,
      languages: languages.languages, defaultLanguage: languages.defaultLanguage,
    });
  });

  api.use(async (req: Request, res: Response, next) => {
    try {
      next((await coach(req, res).coachesHere()) ? undefined : problem(403, "For the business's coaches only."));
    } catch (failure) {
      next(failure);
    }
  });
  api.use(requireRequestHeader);

  /** What maps are drawn with; without tiles, there is none. */
  api.get('/map', (_req, res) => {
    res.json(config.map);
  });

  agendaRoutes(api, coach, booking, customers, signIn);
  trainingRoutes(api, coach, training, customers);
  invitationRoutes(api, signIn, customers);
  giftRoutes(api, signIn, new Gifts(customers, invoicing), shopping, async (req) => (await portal.business(req))?.tenant.currency, config.publicUrl);

  apiEnd(api);
  app.use('/api', api);
  spa(app, { dist: config.dist, devServer: config.devServer, tiles: config.map.tiles });
  app.use(problems);
  return { app, signIn, resolver: portal.resolver };
}
