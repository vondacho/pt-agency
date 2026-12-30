import type { NextFunction, Request, Response, Router } from 'express';
import { relay } from '@pta/portal-kit';
import type { Participant } from './participant.ts';
import { refused, relayed } from './refusals.ts';
import type { Services } from './services.ts';
import { articleNames, UNNAMED } from './shop.ts';

type Json = Record<string, any>;
type ParticipantOf = (req: Request, res: Response) => Promise<Participant>;

/** How the participant's account here was closed. {@code erased}: long ago, nobody knows any more whose it was. */
export interface Closing { by: 'CLIENT' | 'OWNER'; erased?: true }

/** Undefined while the account is open. */
export async function closingOf(services: Services, req: Request, participant: string): Promise<Closing | undefined> {
  return (await services.customer.get<Json>(`/customers/${participant}`, services.of(req))).closing;
}

/** What a closed account may still do: open again, sign up for nothing, look at what a link offers. */
const STILL_POSSIBLE = /^\/(me\/(participant|session\/refresh|closure)|(gifts|invitations)\/lookup)$/;

/**
 * A closed account changes nothing: the health answers erased with it, for one, are not to be sent again. Whose it was
 * long ago is a client no more.
 */
export function openAccountsOnly(services: Services, participantOf: ParticipantOf) {
  return async (req: Request, res: Response, next: NextFunction) => {
    if (req.method === 'GET' || req.method === 'HEAD' || STILL_POSSIBLE.test(req.path)) return next();
    const id = (await participantOf(req, res)).id();
    const closing = id ? await closingOf(services, req, id).catch(() => undefined) : undefined;
    if (closing) throw closing.erased ? refused(403, 'NotLinked') : refused(409, 'AccountClosed');
    next();
  };
}

/** The participant closes their account in the business, told before what they lose, and opens it again. */
export function closureRoutes(api: Router, services: Services, participantOf: ParticipantOf) {
  const { customer } = services;
  const unavailable = 'Your account is temporarily unavailable. Please try again later.';

  async function shown(req: Request, c: Json): Promise<Json> {
    const names = await articleNames(services, req);
    const named = (id: string) => names.get(id) ?? UNNAMED;
    return {
      closed: c.closed, by: c.by ?? null, keptUntil: c.keptUntil,
      // absent: pta-booking does not say; those of a closed account are cancelled as soon as it answers
      sessions: c.sessions?.map((s: Json) => ({ title: s.title, titles: names.get(s.article)?.name === s.title ? names.get(s.article)?.names : undefined,
        start: s.start, stop: s.stop, given: s.given })),
      subscriptions: (c.subscriptions ?? []).map((s: Json) => ({ ...named(s.articleId.id), to: s.validity?.to ?? null,
        sessions: s.quota?.max == null && !s.credits ? null : s.credits ?? 0 })),
      invitations: c.invitations ?? 0,
    };
  }

  api.get('/me/closure', async (req, res) => {
    const id = (await participantOf(req, res)).requireLinked();
    const closure = await customer.get<Json>(`/customers/${id}/closure`, services.of(req)).catch((f) => { throw relay(f, () => null, unavailable); });
    res.json(await shown(req, closure));
  });
  api.post('/me/closure', async (req, res) => {
    const id = (await participantOf(req, res)).requireLinkedFromSpa();
    const closure = await customer.post<Json>(`/customers/${id}/closure`, services.of(req, { body: { by: 'CLIENT' } }))
      .catch((f) => { throw relay(f, () => null, unavailable); });
    res.json(await shown(req, closure));
  });
  /** What the business closed, only the business opens again. */
  api.delete('/me/closure', async (req, res) => {
    const id = (await participantOf(req, res)).requireLinkedFromSpa();
    await customer.delete(`/customers/${id}/closure`, services.of(req, { query: { by: 'CLIENT' } }))
      .catch((f) => { throw relayed(f, (status) => (status === 409 ? 'ClosedByBusiness' : null), unavailable); });
    res.status(204).end();
  });
}
