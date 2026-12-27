import type { Request, RequestHandler, Response, Router } from 'express';
import { bodyText, bodyUuid, claim, displayName, isStatus, problem, relayDetail, type SignIn, uuid } from '@pta/portal-kit';
import { inBusiness, type Json, type Services } from './services.ts';

const UNAVAILABLE = 'The gifts are temporarily unavailable.';
const relay = (f: unknown) => { throw relayDetail(f, UNAVAILABLE); };

/** Passes and subscriptions offered by e-mail: the owner's, free. */
export function giftRoutes(api: Router, services: Services, signIn: SignIn, ownerOnly: RequestHandler): void {
  const customers = services.customer;

  /** Who offers is who is signed in: their first name goes into the e-mail. */
  async function giver(req: Request, res: Response): Promise<Json> {
    const user = (await signIn.user(req, res))!;
    return { kind: 'OWNER', id: user.sub, name: claim(user, 'given_name') ?? displayName(user) };
  }

  /** Why nobody can offer; none when gifts are possible. */
  api.get('/gifts/availability', ownerOnly, async (req, res) => {
    const { obstacle } = await customers.get<Json>('/gifts/availability', inBusiness(req)).catch(relay) as Json;
    res.json({ obstacle: obstacle ?? null });
  });

  /** Everyone's, the latest first, with whose they are. */
  api.get('/gifts', ownerOnly, async (req, res) => {
    const all = await customers.get<Json[]>('/gifts', inBusiness(req)).catch(relay) as Json[];
    res.json(all.map(gift));
  });

  /** Offers a pass or a subscription, for free: the e-mail leaves at once. */
  api.post('/gifts', ownerOnly, async (req, res) => {
    const address = bodyText(req.body?.address)?.trim();
    if (!address) throw problem(400, 'Please give an e-mail address.');
    const body = {
      address, language: bodyText(req.body.language), message: bodyText(req.body.message), article: bodyUuid(req.body.article),
      giver: await giver(req, res),
    };
    if (!body.article) throw problem(400, 'Please choose what to offer.');
    res.status(201).json(gift(await customers.post<Json>('/gifts', inBusiness(req, { body })).catch(refused) as Json));
  });

  /** Another link, to another address if given: the former no longer works. */
  api.post('/gifts/:id/resend', ownerOnly, async (req, res) => {
    const body = { address: bodyText(req.body?.address)?.trim() };
    res.json(gift(await customers.post<Json>(`/gifts/${uuid(req.params.id)}/resend`, inBusiness(req, { body })).catch(refused) as Json));
  });

  /** Its link no longer works. */
  api.delete('/gifts/:id', ownerOnly, async (req, res) => {
    await customers.delete(`/gifts/${uuid(req.params.id)}`, inBusiness(req)).catch(relay);
    res.status(204).end();
  });
}

function refused(f: unknown): never {
  if (isStatus(f, 400) && (f as { body?: Json }).body?.code !== 'GiftMessageInvalid') throw problem(400, 'This is not a valid e-mail address.');
  throw relayDetail(f, UNAVAILABLE);
}

function gift(g: Json): Json {
  return {
    id: g.id, address: g.address ?? null, giver: g.giver?.name ?? null, giverKind: g.giver?.kind ?? null, language: g.language,
    article: g.item?.name ?? null, createdAt: g.createdAt, expiresAt: g.expiresAt ?? null, state: g.state, resends: g.resends,
    customer: g.customerName ? { id: g.customer, name: g.customerName } : null,
  };
}
