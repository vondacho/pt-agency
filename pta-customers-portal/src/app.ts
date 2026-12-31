import express, { type Request, type Response } from 'express';
import {
  apiEnd, bodyDate, bodyText, businessPortal, log, problem, problems, relay, ServiceError, spa, tenantOf, today,
} from '@pta/portal-kit';
import { ZitadelAccounts } from './accounts.ts';
import { Brand } from './brand.ts';
import { closingOf, closureRoutes, openAccountsOnly } from './closure.ts';
import type { Config } from './config.ts';
import { exportRoutes, SIGNED_UP_ONLINE } from './export.ts';
import { acceptGift, giftRoutes } from './gifts.ts';
import { rewardRoutes } from './rewards.ts';
import { accept, invitationRoutes, invited, type Outcome } from './invitations.ts';
import { Participant, requireSpa } from './participant.ts';
import { Services } from './services.ts';
import { sessionRoutes } from './sessions.ts';
import { shopRoutes } from './shop.ts';
import { libraryRoutes } from './library.ts';
import { trainingRoutes } from './training.ts';
import { refused, relayed } from './refusals.ts';

type Json = Record<string, any>;
const GENDERS = new Set(['FEMALE', 'MALE']);

/**
 * The business's site for its customers: public, its API too but for each customer's own space (their account linked
 * to a participant of the business). The business is the host's, as pta-tenant registers it, or a fixed one.
 */
export function createApp(config: Config, accounts?: ZitadelAccounts) {
  const portal = businessPortal(config, 'WWW', false);
  const { app, signIn } = portal;
  const services = new Services(config);
  const brand = new Brand(config.brand, portal.registry);
  const zitadel = accounts ?? new ZitadelAccounts(config.oidcUrl, config.registration.clientId, config.registration.clientSecret);
  const participants = new WeakMap<Request, Promise<Participant>>();
  const participantOf = (req: Request, res: Response) => {
    let found = participants.get(req);
    if (!found) {
      found = Participant.of(req, res, signIn);
      participants.set(req, found);
    }
    return found;
  };

  app.get('/brand/:file', (req, res, next) => brand.serve(req, res).catch(next));

  const api = express.Router();
  api.use(express.json({ limit: '1mb' }));

  api.use(openAccountsOnly(services, participantOf));

  /** The brand of the site's business, for the SPA: read once, before it starts. */
  api.get('/brand', async (req, res) => {
    res.json(brand.document(await portal.business(req)));
  });

  /** What maps are drawn with; without tiles, there is none. */
  api.get('/map', (_req, res) => {
    res.json(config.map);
  });

  /**
   * Who is signed in, for the SPA; anonymous visitors get {@code authenticated: false}. {@code newcomer}: never a
   * customer of the business, so offered its trial (anonymous or not linked: true). {@code closed}: by whom their account was.
   */
  api.get('/me', async (req, res) => {
    const participant = await participantOf(req, res);
    if (!participant.signedIn) return void res.json({ authenticated: false, linked: false, newcomer: true });
    const id = participant.id();
    if (!id) return void res.json({ authenticated: true, name: participant.displayName(), linked: false, newcomer: true });
    // pta-customer not answering: offered anyway, its rule refuses the trial to who has been a customer
    const [newcomer, closing] = await Promise.all([
      services.customer.get<Json>(`/customers/${id}/purchases/newcomer`, services.of(req)).then((n) => n.newcomer === true, () => true),
      closingOf(services, req, id).catch(() => undefined),
    ]);
    // forgotten since: they come back as anyone new
    if (closing?.erased) return void res.json({ authenticated: true, name: participant.displayName(), linked: false, newcomer: true });
    // a closed account is nobody's here until it is opened again: no space, no booking, no shop
    if (closing) return void res.json({ authenticated: true, name: participant.displayName(), linked: false, closed: closing.by, newcomer: false });
    res.json({ authenticated: true, name: participant.displayName(), linked: true, newcomer });
  });

  /**
   * The sign-up of a participant, after creating an account and checking its e-mail at the identity provider: the
   * profile pta-customer needs, then the account linked to the participant. A customer the business already knows by
   * this (verified) e-mail is linked rather than created again; who was forgotten, long after closing their account,
   * signs up as anyone new. With an invitation, a new one gets their free pass; with a
   * gift, anyone gets it.
   */
  api.post('/me/participant', async (req, res) => {
    const participant = await participantOf(req, res);
    if (!participant.signedIn) throw problem(401, 'Please sign in.');
    requireSpa(req);
    const former = participant.id();
    if (former && !(await closingOf(services, req, former).catch(() => undefined))?.erased) throw refused(409, 'AlreadyLinked');
    const email = participant.email();
    if (!email) throw refused(403, 'NoEmail');
    if (!participant.emailVerified()) throw refused(403, 'EmailNotConfirmed');
    const names = participant.names();
    if (!names) throw refused(403, 'NoName');
    const input = checked(req.body);
    const invitation = invited(req.body.invitation);
    const gift = bodyText(req.body.gift);
    const business = tenantOf(req);
    const account = participant.accountId()!;
    try {
      const found = await services.customer.get<Json[]>('/customers', services.of(req, { query: { email: `eq:${email}` } }));
      let linked: { participant: string; known: boolean };
      let outcome: Outcome | undefined;
      if (found.length === 0) {
        const created = await services.customer.post<Json>('/customers', services.of(req, { body: newCustomer(input, names, email) }));
        linked = { participant: created.id, known: false };
        // before the account is linked: if that fails, they are known when they try again, and the invitation theirs
        if (invitation) outcome = await accept(services, req, created.id, invitation, true);
      } else if (found.length === 1) {
        // a customer the business knows by this e-mail: linked, unless another account is linked to it already
        const customer = found[0].id.id;
        if ((await zitadel.linkedTo(business, customer)).some((a) => a.userId !== account)) {
          throw refused(409, 'RecordTaken');
        }
        linked = { participant: customer, known: true };
        if (invitation) outcome = await accept(services, req, customer, invitation, false);
      } else {
        throw refused(409, 'SeveralRecords');
      }
      const gifted = gift ? await acceptGift(services, req, linked.participant, gift) : undefined;
      await zitadel.link(business, account, linked.participant);
      log.info(`account ${account} linked to participant ${linked.participant} (${linked.known ? 'known' : 'new'})`);
      res.status(201).json({ ...linked, invitation: outcome, gift: gifted });
    } catch (failure) {
      // only pta-customer judges the details: Zitadel refusing the site is no mistake of theirs
      const ours = failure instanceof ServiceError && failure.service === 'zitadel';
      throw relayed(ours ? new Error(String(failure)) : failure, (status) => (status === 400 ? 'CheckDetails' : null), 'Signing up is temporarily unavailable. Please try again later.');
    }
  });

  /**
   * Ends the site's own session (the identity provider's stays): the next sign-in, silent, brings a token with the
   * account's link to its participant.
   */
  api.post('/me/session/refresh', (req, res) => {
    requireSpa(req);
    signIn.endLocal(req, res);
    res.status(204).end();
  });

  closureRoutes(api, services, participantOf);
  invitationRoutes(api, services, participantOf);
  giftRoutes(api, services, participantOf, config.publicUrl);
  rewardRoutes(api, services, participantOf);
  sessionRoutes(api, services, participantOf, config.publicUrl);
  shopRoutes(api, services, participantOf, config.publicUrl);
  trainingRoutes(api, services, participantOf);
  libraryRoutes(api, services, participantOf);
  exportRoutes(api, services, participantOf, async (req) => String(brand.document(await portal.business(req)).name));

  apiEnd(api);
  app.use('/api', api);
  spa(app, { dist: config.dist, devServer: config.devServer, tiles: config.map.tiles });
  app.use(problems);
  return { app, signIn, resolver: portal.resolver };
}

interface NewParticipant {
  salutation?: string;
  birth: string;
  gender: string;
  phone?: string;
  delivery: { streetNo?: string; zip: string; city: string; region?: string; country: string };
}

function checked(body: unknown): NewParticipant {
  const b = (body ?? {}) as Json;
  const d = b.delivery != null && typeof b.delivery === 'object' ? b.delivery : undefined;
  const birth = bodyDate(b.birth);
  const gender = bodyText(b.gender);
  const blank = (v: unknown) => v == null || typeof v !== 'string' || !v.trim();
  if (birth == null || gender == null || !GENDERS.has(gender) || d == null || blank(d.zip) || blank(d.city) || blank(d.country)) {
    throw refused(400, 'DetailsMissing');
  }
  if (birth >= today()) throw refused(400, 'BirthDatePast');
  return { salutation: bodyText(b.salutation), birth, gender, phone: bodyText(b.phone), delivery: d };
}

function newCustomer(p: NewParticipant, [first, last]: [string, string], email: string): Json {
  const trim = (v: string | undefined) => (v == null || !v.trim() ? null : v.trim());
  const d = p.delivery;
  return {
    salutation: trim(p.salutation),
    firstName: { content: first.trim() },
    lastName: { content: last.trim() },
    birth: { date: p.birth },
    gender: p.gender,
    delivery: { streetNo: trim(d.streetNo), zip: d.zip.trim(), city: d.city.trim(), region: trim(d.region), country: d.country.trim() },
    email: { address: email },
    phone: trim(p.phone) == null ? null : { number: p.phone!.trim() },
    notes: SIGNED_UP_ONLINE,
  };
}
