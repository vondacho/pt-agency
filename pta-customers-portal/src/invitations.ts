import type { Request, Response, Router } from 'express';
import { bodyText, bodyUuid, isStatus, log, problem, relay, ServiceError } from '@pta/portal-kit';
import { type Participant, requireSpa } from './participant.ts';
import type { Services } from './services.ts';
import { namesOf } from './translations.ts';

type Json = Record<string, any>;

const UNAVAILABLE = 'The invitation cannot be read right now. Please try again later.';

/** The link and the session chosen, sent when registering. */
export interface Invited {
  token: string;
  session: string;
}

/** What became of an invitation: the pass GIVEN; REFUSED (not for them); FAILED, to ask again later. */
export type Outcome = 'GIVEN' | 'REFUSED' | 'FAILED';

/** The invitation in a registration's body, if any. */
export function invited(value: unknown): Invited | undefined {
  if (value == null) return undefined;
  const input = value as Json;
  const token = bodyText(input.token);
  const session = bodyUuid(input.session);
  if (!token || !session) throw problem(400, 'Please choose your free session.');
  return { token, session };
}

/**
 * The customer uses the link. {@code registering}: they were created just now, which is when an invitation is theirs
 * to take; asked twice then, as only the first answer may be lost.
 */
export async function accept(services: Services, req: Request, customer: string, { token, session }: Invited, registering: boolean): Promise<Outcome> {
  const body = { token, customer, session, registering };
  for (let attempt = registering ? 2 : 1; ; attempt--) {
    try {
      await services.customer.post('/invitations/acceptance', services.of(req, { body }));
      return 'GIVEN';
    } catch (failure) {
      if (failure instanceof ServiceError && failure.status < 500) return 'REFUSED';
      log.warn(`invitation not applied for participant ${customer}: ${String(failure)}`);
      if (attempt <= 1) return 'FAILED';
    }
  }
}

/** The link of an invitation: public, its token in the body only (addresses are logged). */
export function invitationRoutes(api: Router, services: Services, participantOf: (req: Request, res: Response) => Promise<Participant>): void {
  /** Whether it works still, who invites, and the sessions to choose from. */
  api.post('/invitations/lookup', async (req, res) => {
    requireSpa(req);
    const token = bodyText(req.body?.token);
    if (!token) throw problem(400, 'The request is not valid.');
    try {
      const offer = await services.customer.post<Json>('/invitations/lookup', services.of(req, { body: { token } }));
      const wanted = new Set<string>(offer.sessions ?? []);
      const articles = wanted.size === 0 ? []
        : await services.shopping.get<Json[]>('/articles', services.of(req, { query: { tag: ['SESSION'] } }));
      res.json({
        state: offer.state, inviter: offer.inviter ?? null,
        sessions: articles.filter((a) => wanted.has(a.id?.id)).map((a) => ({ id: a.id.id, name: a.name?.content, names: namesOf(a) })),
      });
    } catch (failure) {
      if (isStatus(failure, 404)) return void res.json({ state: 'UNKNOWN', inviter: null, sessions: [] });
      throw relay(failure, () => null, UNAVAILABLE);
    }
  });

  /** The free pass that could not be given when registering, asked again by the same participant. */
  api.post('/me/invitation', async (req, res) => {
    const id = (await participantOf(req, res)).requireLinkedFromSpa();
    const input = invited(req.body);
    if (!input) throw problem(400, 'The request is not valid.');
    res.json({ invitation: await accept(services, req, id, input, false) });
  });
}
