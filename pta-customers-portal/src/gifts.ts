import type { Request, Response, Router } from 'express';
import { bodyText, type Giver, Gifts, isStatus, problem, publicUrl, relay, tenantOf, uuid } from '@pta/portal-kit';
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

/**
 * The link of a gift, a pass or a subscription: public, its token in the body only (addresses are logged). And the gifts
 * a participant offers and pays.
 */
export function giftRoutes(api: Router, services: Services, participantOf: (req: Request, res: Response) => Promise<Participant>,
  configuredUrl: string | undefined): void {
  const gifts = new Gifts(services.customer, services.invoicing);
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

  /** Offered in the participant's own name (pta-customer knows it by their id). */
  const giver = async (req: Request, res: Response): Promise<Giver> => ({ kind: 'CUSTOMER', id: (await participantOf(req, res)).requireLinkedFromSpa() });
  const back = (req: Request) => {
    const site = publicUrl(req, configuredUrl);
    return { successUrl: `${site}/shop/payment?order={order}`, cancelUrl: `${site}/?gift=unpaid` };
  };

  /** Those they offered, the latest first: what became of each, not who used it. */
  api.get('/me/gifts', async (req, res) => {
    const id = (await participantOf(req, res)).requireLinked();
    // how a payment is refunded is the owner's business
    res.json((await gifts.list(tenantOf(req), id)).map(({ view: { refundable: _, ...view } }) => view));
  });
  /** Offers one: {@code checkoutUrl}, where to pay it; it leaves once paid. */
  api.post('/me/gifts', async (req, res) => {
    res.status(201).json(await gifts.offerAndPay(tenantOf(req), req.body, await giver(req, res), back(req)));
  });
  /** Where to pay one that was not. */
  api.post('/me/gifts/:id/payment', async (req, res) => {
    res.json({ checkoutUrl: await gifts.checkout(tenantOf(req), uuid(req.params.id), await giver(req, res), bodyText(req.body?.language), back(req)) });
  });
  api.post('/me/gifts/:id/resend', async (req, res) => {
    const { id, address, resends } = await gifts.sendAgain(tenantOf(req), uuid(req.params.id), req.body, (await giver(req, res)).id);
    res.json({ id, address, resends });
  });
  /** One not paid: once it is, only the owner cancels and refunds it. */
  api.delete('/me/gifts/:id', async (req, res) => {
    await gifts.cancel(tenantOf(req), uuid(req.params.id), (await giver(req, res)).id);
    res.status(204).end();
  });
}
