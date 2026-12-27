import type { Request, Response, Router } from 'express';
import { bodyText, isStatus, problem, relay } from '@pta/portal-kit';
import { type Outcome, use } from './invitations.ts';
import { type Participant, requireSpa } from './participant.ts';
import type { Services } from './services.ts';
import { namesOf } from './translations.ts';

type Json = Record<string, any>;

const UNAVAILABLE = 'The gift cannot be read right now. Please try again later.';

/** The customer uses the gift's link; the same customer may ask again, for one gift. */
export function acceptGift(services: Services, req: Request, customer: string, token: string): Promise<Outcome> {
  return use(services, req, '/gifts/acceptance', { token, customer }, 2);
}

/** The link of a gift, a pass or a subscription: public, its token in the body only (addresses are logged). */
export function giftRoutes(api: Router, services: Services, participantOf: (req: Request, res: Response) => Promise<Participant>): void {
  const tokenOf = (req: Request) => {
    const token = bodyText(req.body?.token);
    if (!token) throw problem(400, 'The request is not valid.');
    return token;
  };

  /** Whether it works still, who offers what, and their message. */
  api.post('/gifts/lookup', async (req, res) => {
    requireSpa(req);
    const token = tokenOf(req);
    try {
      const gift = await services.customer.post<Json>('/gifts/lookup', services.of(req, { body: { token } }));
      // its name in the other languages, if the catalogue has it still
      const article = await services.shopping.get<Json>(`/articles/${gift.item.article}`, services.of(req)).catch(() => undefined);
      res.json({
        state: gift.state, giver: gift.giver ?? null, language: gift.language, message: gift.message ?? null, expiresAt: gift.expiresAt ?? null,
        item: { name: gift.item.name, names: namesOf(article), duration: gift.item.duration, sessions: gift.item.sessions ?? null },
      });
    } catch (failure) {
      if (isStatus(failure, 404)) return void res.json({ state: 'UNKNOWN' });
      throw relay(failure, () => null, UNAVAILABLE);
    }
  });

  /** A participant takes the gift. */
  api.post('/me/gift', async (req, res) => {
    const id = (await participantOf(req, res)).requireLinkedFromSpa();
    res.json({ gift: await acceptGift(services, req, id, tokenOf(req)) });
  });
}
