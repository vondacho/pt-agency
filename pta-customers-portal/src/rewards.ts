import type { Request, Response, Router } from 'express';
import { bodyUuid, problem, relay, ServiceError, uuid } from '@pta/portal-kit';
import type { Participant } from './participant.ts';
import type { Services } from './services.ts';
import { namesOf } from './translations.ts';

type Json = Record<string, any>;

const UNAVAILABLE = 'The rewards are temporarily unavailable.';
/** Told by their code: the page says them in the visitor's language. */
const REFUSED = new Set(['FreePassAlreadyHeld', 'SessionNotOffered', 'RewardNotOpen']);

/** What the owner gives who brings new clients; nothing while it cannot be read, not to keep the page from what matters. */
export async function rewardSettings(services: Services, req: Request): Promise<{ forInvitations: boolean; forGifts: Record<string, number> }> {
  const s = await services.customer.get<Json>('/reward-settings', services.of(req)).catch((): Json => ({}));
  return { forInvitations: s.forInvitations === true, forGifts: s.forGifts ?? {} };
}

/** What a participant gets for the new clients they bring: theirs only, and never who the new client is. */
export function rewardRoutes(api: Router, services: Services, participantOf: (req: Request, res: Response) => Promise<Participant>): void {
  /** By article: the months or sessions a participant gets once a new client uses the one they offered. */
  api.get('/me/reward-offers', async (req, res) => {
    (await participantOf(req, res)).requireLinked();
    res.json((await rewardSettings(services, req)).forGifts);
  });

  /** The latest first; those to choose with the sessions to choose from. */
  api.get('/me/rewards', async (req, res) => {
    const id = (await participantOf(req, res)).requireLinked();
    const earned = await services.customer.get<Json[]>('/rewards', services.of(req, { query: { client: id } }))
      .catch((f) => { throw relay(f, () => null, UNAVAILABLE); });
    const articles = new Map<string, Json>();
    if (earned.length) {
      const all = await services.shopping.get<Json[]>('/articles', services.of(req, { query: { tag: ['SESSION', 'SUBSCRIPTION', 'PASS'], onSale: false } }))
        .catch((f) => {
          // names are a nicety, unless there is one to choose
          if (earned.some((r) => r.state === 'TO_CHOOSE')) throw relay(f, () => null, UNAVAILABLE);
          return [];
        });
      for (const a of all) articles.set(a.id.id, a);
    }
    const named = (article: string) => ({ name: articles.get(article)?.name?.content, names: namesOf(articles.get(article)) });
    res.json(earned.map((r) => ({
      id: r.id, kind: r.kind, amount: r.amount, state: r.state, earnedAt: r.earnedAt, chooseBefore: r.chooseBefore, from: r.from, to: r.to,
      ...(r.article ? named(r.article) : {}), ...(r.articleName ? { name: r.articleName } : {}),
      sessions: (r.sessions ?? []).filter((s: string) => articles.has(s)).map((s: string) => ({ id: s, ...named(s) })),
    })));
  });

  /** Takes a free session, valid one month from today. */
  api.post('/me/rewards/:id/choice', async (req, res) => {
    const client = (await participantOf(req, res)).requireLinkedFromSpa();
    const session = bodyUuid(req.body?.session);
    if (!session) throw problem(400, 'Please choose your free session.');
    await services.customer.post(`/rewards/${uuid(req.params.id)}/choice`, services.of(req, { body: { client, session } })).catch((f) => {
      const code = f instanceof ServiceError ? f.code() : undefined;
      if (code && REFUSED.has(code)) throw problem((f as ServiceError).status, 'This session cannot be chosen.', code);
      throw relay(f, () => null, UNAVAILABLE);
    });
    res.status(204).end();
  });
}
