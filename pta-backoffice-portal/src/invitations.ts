import type { Request, RequestHandler, Response, Router } from 'express';
import {
  bodyText, bodyUuid, claim, displayName, isStatus, problem, relayDetail, rolesHere, type SignIn, uuid,
} from '@pta/portal-kit';
import type { FormerClients } from './former.ts';
import { articleNames, inBusiness, type Json, type Services } from './services.ts';

const UNAVAILABLE = 'The invitations are temporarily unavailable.';
const relay = (f: unknown) => { throw relayDetail(f, UNAVAILABLE); };

/** The invitations of new clients by e-mail: the staff's; what they offer is the owner's to decide. */
export function invitationRoutes(api: Router, services: Services, signIn: SignIn, ownerOnly: RequestHandler, former: FormerClients): void {
  const customers = services.customer;

  /** Who invites is who is signed in: their first name goes into the e-mail. */
  async function inviter(req: Request, res: Response): Promise<Json> {
    const user = (await signIn.user(req, res))!;
    const roles = await rolesHere(signIn, req, res);
    return { kind: roles.has('owner') ? 'OWNER' : 'STAFF', id: user.sub, name: claim(user, 'given_name') ?? displayName(user) };
  }

  /** The latest first, with who registered and the session they chose. */
  api.get('/invitations', async (req, res) => {
    const sent = await customers.get<Json[]>('/invitations', inBusiness(req)).catch(relay);
    const names = sent.some((i) => i.session) ? await articleNames(services, req) : new Map<string, string>();
    const gone = sent.some((i) => i.customer) ? await former.ids(req, res).catch(relay) as Set<string> : new Set<string>();
    res.json(sent.map((i) => ({
      id: i.id, address: gone.has(i.customer) ? null : i.address ?? null, inviter: i.inviter?.name ?? null, inviterKind: i.inviter?.kind ?? null,
      language: i.language, sentAt: i.sentAt, expiresAt: i.expiresAt, state: i.state,
      customer: gone.has(i.customer) ? { id: i.customer, name: null, former: true } : i.customerName ? { id: i.customer, name: i.customerName } : null,
      session: names.get(i.session) ?? null,
    })));
  });

  /** Sends one; to an address with an open one, it replaces it. */
  api.post('/invitations', async (req, res) => {
    const address = bodyText(req.body?.address)?.trim();
    if (!address) throw problem(400, 'Please give an e-mail address.');
    const body = { address, language: bodyText(req.body.language), inviter: await inviter(req, res) };
    const sent = await customers.post<Json>('/invitations', inBusiness(req, { body })).catch((f) => {
      if (isStatus(f, 400)) throw problem(400, 'This is not a valid e-mail address.');
      return relay(f);
    });
    res.status(201).json({ id: sent.id, address: sent.address, expiresAt: sent.expiresAt });
  });

  /** How many more people who is signed in may invite this year; none given: no limit (the owner). */
  api.get('/invitations/left', async (req, res) => {
    const { kind, id } = await inviter(req, res);
    const { left } = await customers.get<Json>('/invitations/left', inBusiness(req, { query: { kind, inviter: id } })).catch(relay) as Json;
    res.json({ left });
  });

  /** Its link no longer works. */
  api.delete('/invitations/:id', async (req, res) => {
    await customers.delete(`/invitations/${uuid(req.params.id)}`, inBusiness(req)).catch(relay);
    res.status(204).end();
  });

  api.get('/invitation-settings', async (req, res) => {
    res.json(settings(await customers.get<Json>('/invitation-settings', inBusiness(req)).catch(relay)));
  });

  api.put('/invitation-settings', ownerOnly, async (req, res) => {
    const input = (req.body ?? {}) as Json;
    if (!Array.isArray(input.sessions)) throw problem(400, 'Please choose the sessions to offer.');
    const limit = (value: unknown) => (Number.isInteger(value) ? value : undefined);
    const body = {
      sessions: input.sessions.map((s: unknown) => bodyUuid(s)),
      clientsMayInvite: input.clientsMayInvite === true,
      perClientPerYear: limit(input.perClientPerYear), perCoachPerYear: limit(input.perCoachPerYear), perStaffPerYear: limit(input.perStaffPerYear),
    };
    res.json(settings(await customers.put<Json>('/invitation-settings', inBusiness(req, { body })).catch(relay)));
  });
}

function settings(s: Json): Json {
  return {
    sessions: s.sessions ?? [], clientsMayInvite: s.clientsMayInvite === true, perClientPerYear: s.perClientPerYear,
    perCoachPerYear: s.perCoachPerYear, perStaffPerYear: s.perStaffPerYear, obstacle: s.obstacle ?? null,
  };
}
