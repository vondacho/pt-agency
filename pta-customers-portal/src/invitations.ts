import type { Request, Response, Router } from 'express';
import { bodyText, bodyUuid, isStatus, log, problem, relay, ServiceError, uuid } from '@pta/portal-kit';
import { type Participant, requireSpa } from './participant.ts';
import { rewardSettings } from './rewards.ts';
import type { Services } from './services.ts';
import { namesOf } from './translations.ts';

type Json = Record<string, any>;

const UNAVAILABLE = 'The invitation cannot be read right now. Please try again later.';
const SENDING_UNAVAILABLE = 'The invitations are temporarily unavailable.';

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
  return use(services, req, '/invitations/acceptance', { token, customer, session, registering }, registering ? 2 : 1);
}

/** Uses a link for the customer, asked up to {@code attempts} times while the service does not answer. */
export async function use(services: Services, req: Request, path: string, body: Json, attempts: number): Promise<Outcome> {
  for (let attempt = attempts; ; attempt--) {
    try {
      await services.customer.post(path, services.of(req, { body }));
      return 'GIVEN';
    } catch (failure) {
      if (failure instanceof ServiceError && failure.status < 500) return 'REFUSED';
      log.warn(`${path} failed for participant ${body.customer}: ${String(failure)}`);
      if (attempt <= 1) return 'FAILED';
    }
  }
}

/** Why an invitation is not sent, in words that never tell whether the address is a client's. */
const REFUSALS: Record<string, string> = {
  AddressNotInvitable: "This address can't be invited.",
  InvitationLimitReached: 'No invitation left for now.',
  ClientsMayNotInvite: 'Invitations are closed for now.',
  InvitationsUnavailable: 'Invitations are closed for now.',
};

/**
 * The link of an invitation: public, its token in the body only (addresses are logged). And the invitations a
 * participant sends, if the owner lets clients invite.
 */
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
        state: offer.state, inviter: offer.inviter ?? null, language: offer.language,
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

  /** Whether clients may invite and get a reward, how many the participant may still send this year, and theirs, the latest first. */
  api.get('/me/invitations', async (req, res) => {
    const id = (await participantOf(req, res)).requireLinked();
    try {
      const [settings, { left }, sent, rewards] = await Promise.all([
        services.customer.get<Json>('/invitation-settings', services.of(req)),
        services.customer.get<Json>(`/invitations/left/${id}`, services.of(req)),
        services.customer.get<Json[]>('/invitations', services.of(req, { query: { inviter: id } })),
        rewardSettings(services, req),
      ]);
      res.json({
        open: settings.clientsMayInvite === true && !settings.obstacle, left, rewarded: rewards.forInvitations,
        // whether someone registered, not who: they may use another address than the one invited
        sent: sent.map((i) => ({ id: i.id, address: i.address, state: i.state, sentAt: i.sentAt, expiresAt: i.expiresAt })),
      });
    } catch (failure) {
      throw relay(failure, () => null, SENDING_UNAVAILABLE);
    }
  });

  /** Sends one, in the participant's own name (pta-customer knows it by their id). */
  api.post('/me/invitations', async (req, res) => {
    const id = (await participantOf(req, res)).requireLinkedFromSpa();
    const address = bodyText(req.body?.address)?.trim();
    if (!address) throw problem(400, 'Please give an e-mail address.', 'InvalidAddress');
    const body = { address, language: bodyText(req.body.language), inviter: { kind: 'CUSTOMER', id } };
    try {
      const sent = await services.customer.post<Json>('/invitations', services.of(req, { body }));
      res.status(201).json({ id: sent.id, address: sent.address, expiresAt: sent.expiresAt });
    } catch (failure) {
      if (isStatus(failure, 400)) throw problem(400, 'This is not a valid e-mail address.', 'InvalidAddress');
      const code = failure instanceof ServiceError ? failure.code() : undefined;
      if (code && REFUSALS[code]) throw problem((failure as ServiceError).status, REFUSALS[code], code);
      throw relay(failure, () => null, SENDING_UNAVAILABLE);
    }
  });

  /** One of theirs: its link no longer works. */
  api.delete('/me/invitations/:id', async (req, res) => {
    const id = (await participantOf(req, res)).requireLinkedFromSpa();
    await services.customer.delete(`/invitations/${uuid(req.params.id)}`, services.of(req, { query: { inviter: id } }))
      .catch((f) => { throw relay(f, () => null, SENDING_UNAVAILABLE); });
    res.status(204).end();
  });
}
