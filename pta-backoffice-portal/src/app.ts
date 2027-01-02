import express from 'express';
import {
  apiEnd, brandFiles, businessPortal, displayName, languagesOf, problems, requireRequestHeader, requireRole, rolesHere,
  spa, tenantOf, ZitadelApi, ZitadelPeople,
} from '@pta/portal-kit';
import { BrandEditor, brandRoutes } from './brand.ts';
import type { Config } from './config.ts';
import { customerRoutes } from './customers.ts';
import { FormerClients } from './former.ts';
import { Geocoder, mapRoutes } from './geocoding.ts';
import { giftRoutes } from './gifts.ts';
import { invitationRoutes } from './invitations.ts';
import { rewardRoutes } from './rewards.ts';
import { moneyRoutes } from './marketplace.ts';
import { orderRoutes } from './orders.ts';
import { SecondFactors } from './second-factor.ts';
import { Services } from './services.ts';
import { sessionRoutes } from './sessions.ts';
import { shopRoutes } from './shop.ts';
import { equipmentRoutes } from './equipment.ts';
import { type People, teamRoutes } from './team.ts';
import { venueRoutes } from './venues.ts';

/** The role every API call but {@code /api/me} requires. */
export const STAFF = 'staff';
/** The business's owner: its money and settings (e.g. where its customers' payments go), its marketplace, its brand, free passes, free gifts and their refunds, its team, what invitations offer, clients' rewards. */
export const OWNER = 'owner';

/**
 * The business's back office, for its staff: everything behind sign-in; the API for the business's staff only (its
 * owner's for its payments' setup, its marketplace, its brand and giving free passes). The business is the host's, as pta-tenant registers it.
 */
export function createApp(config: Config, played?: People) {
  const portal = businessPortal(config, 'BACKOFFICE', true);
  const { app, signIn } = portal;
  const services = new Services(config);
  const people = played ?? (config.team
    && new ZitadelPeople(new ZitadelApi(config.oidcUrl, config.team.clientId, config.team.clientSecret), config.team.projectId));

  app.get('/brand/:file', brandFiles(portal.resolver));

  const api = express.Router();
  api.use(express.json({ limit: '1mb' }));

  /** Who is signed in: someone who is not staff is told they have no access instead of getting errors. */
  api.get('/me', async (req, res) => {
    const user = (await signIn.user(req, res))!;
    const roles = await rolesHere(signIn, req, res);
    const business = await portal.business(req);
    const id = tenantOf(req);
    const languages = languagesOf(business, config.languages, config.defaultLanguage);
    res.json({
      name: displayName(user),
      staff: roles.has(STAFF),
      owner: roles.has(OWNER),
      business: { id, name: business?.tenant.name ?? id, currency: business?.tenant.currency ?? null },
      languages: languages.languages,
      defaultLanguage: languages.defaultLanguage,
    });
  });

  api.use(['/payments/onboarding', '/payments/received', '/marketplace', '/brand'], requireRole(signIn, OWNER));
  api.use(requireRole(signIn, STAFF));
  api.use(requireRequestHeader);

  shopRoutes(api, services);
  const former = new FormerClients(services, signIn);
  const secondFactors = new SecondFactors(services, people);
  customerRoutes(api, services, requireRole(signIn, OWNER), former, secondFactors, signIn);
  invitationRoutes(api, services, signIn, requireRole(signIn, OWNER), former);
  rewardRoutes(api, services, requireRole(signIn, OWNER), former);
  giftRoutes(api, services, signIn, requireRole(signIn, OWNER), config.publicUrl);
  orderRoutes(api, services, former);
  sessionRoutes(api, services, former);
  venueRoutes(api, services);
  equipmentRoutes(api, services, signIn, requireRole(signIn, OWNER));
  mapRoutes(api, config.map, new Geocoder(config.geocoderUrl));
  moneyRoutes(api, services, signIn, config.publicUrl);
  teamRoutes(api, services, requireRole(signIn, OWNER), people, (req) => portal.business(req),
    { all: config.languages, first: config.defaultLanguage }, secondFactors, signIn);
  brandRoutes(api, new BrandEditor(services, () => portal.resolver.forget()));

  apiEnd(api);
  app.use('/api', api);
  spa(app, { dist: config.dist, devServer: config.devServer, tiles: config.map.tiles });
  app.use(problems);
  return { app, signIn, resolver: portal.resolver };
}
