import type { Request, Response, Router } from 'express';
import {
  bodyText, claim, displayName, giftable, type Giver, type Gifts, log, publicUrl, type Service, type SignIn, tenantOf, uuid,
} from '@pta/portal-kit';

/** The passes and subscriptions a coach offers by e-mail and pays, for the business of the host: their own only. */
export function giftRoutes(api: Router, signIn: SignIn, gifts: Gifts, shopping: Service,
  currencyOf: (req: Request) => Promise<string | null | undefined>, configuredUrl: string | undefined): void {
  async function giver(req: Request, res: Response): Promise<Giver> {
    const user = (await signIn.user(req, res))!;
    return { kind: 'COACH', id: user.sub, name: claim(user, 'given_name') ?? displayName(user), email: claim(user, 'email') };
  }
  const back = (req: Request) => {
    const page = `${publicUrl(req, configuredUrl)}/gifts`;
    return { successUrl: `${page}?order={order}`, cancelUrl: `${page}?cancelled=1` };
  };

  /** Why they cannot offer, if so; what can be offered, for how much (null when the shop does not answer); and those they offered, the latest first. */
  api.get('/gifts', async (req, res) => {
    const tenant = tenantOf(req);
    const { id } = await giver(req, res);
    const [obstacle, articles, offered, currency] = await Promise.all([
      gifts.obstacle(tenant, 'COACH'),
      shopping.get<Record<string, any>[]>('/articles', { tenant, query: { tag: ['SUBSCRIPTION', 'PASS'], onSale: true } })
        // the gifts offered still show
        .then(giftable, (f) => { log.warn(`gifts without what can be offered: ${String(f)}`); return null; }),
      gifts.list(tenant, id),
      currencyOf(req),
    ]);
    // how a payment is refunded is the owner's business
    res.json({ obstacle, articles, currency: currency ?? 'CHF', offered: offered.map(({ view: { refundable: _, ...view } }) => view) });
  });

  /** Offers one: {@code checkoutUrl}, where to pay it; it leaves once paid. */
  api.post('/gifts', async (req, res) => {
    res.status(201).json(await gifts.offerAndPay(tenantOf(req), req.body, await giver(req, res), back(req)));
  });
  /** Where to pay one that was not. */
  api.post('/gifts/:id/payment', async (req, res) => {
    res.json({ checkoutUrl: await gifts.checkout(tenantOf(req), uuid(req.params.id), await giver(req, res), bodyText(req.body?.language), back(req)) });
  });
  /** How a payment goes. */
  api.get('/gifts/payments/:order', async (req, res) => {
    res.json(await gifts.payment(tenantOf(req), uuid(req.params.order), await giver(req, res)));
  });
  api.post('/gifts/:id/resend', async (req, res) => {
    const { refundable: _, ...sent } = await gifts.sendAgain(tenantOf(req), uuid(req.params.id), req.body, (await giver(req, res)).id);
    res.json(sent);
  });
  /** One not paid: once it is, only the owner cancels and refunds it. */
  api.delete('/gifts/:id', async (req, res) => {
    await gifts.cancel(tenantOf(req), uuid(req.params.id), (await giver(req, res)).id);
    res.status(204).end();
  });
}
