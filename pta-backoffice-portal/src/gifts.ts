import type { Request, RequestHandler, Response, Router } from 'express';
import { bodyText, claim, displayName, type Giver, Gifts, publicUrl, rolesHere, type SignIn, tenantOf, uuid } from '@pta/portal-kit';
import type { Json, Services } from './services.ts';

/** Passes and subscriptions offered by e-mail: the owner's are free, the staff pay theirs. The owner sees and refunds everyone's. */
export function giftRoutes(api: Router, services: Services, signIn: SignIn, ownerOnly: RequestHandler, configuredUrl: string | undefined): void {
  const gifts = new Gifts(services.customer, services.invoicing);

  /** Who offers is who is signed in: their first name goes into the e-mail. */
  async function giver(req: Request, res: Response): Promise<Giver> {
    const user = (await signIn.user(req, res))!;
    const owner = (await rolesHere(signIn, req, res)).has('owner');
    return { kind: owner ? 'OWNER' : 'STAFF', id: user.sub, name: claim(user, 'given_name') ?? displayName(user), email: claim(user, 'email') };
  }
  /** Whose gifts they may touch: the owner anyone's, the staff their own. */
  const only = (g: Giver) => (g.kind === 'OWNER' ? undefined : g.id);
  const back = (req: Request) => {
    const page = `${publicUrl(req, configuredUrl)}/gifts`;
    return { successUrl: `${page}?order={order}`, cancelUrl: `${page}?cancelled=1` };
  };

  /** Why they cannot offer; none when they can. */
  api.get('/gifts/availability', async (req, res) => {
    res.json({ obstacle: await gifts.obstacle(tenantOf(req), (await giver(req, res)).kind) });
  });

  /** The latest first: everyone's for the owner, with whose they are now; their own for the staff, who are not told. */
  api.get('/gifts', async (req, res) => {
    const me = await giver(req, res);
    const all = await gifts.list(tenantOf(req), only(me));
    res.json(all.map(({ gift, view: { refundable, ...view } }) => (me.kind === 'OWNER'
      ? { ...view, refundable, ...whose(gift), customer: customerOf(gift) }
      : { ...view, ...whose(gift) })));
  });

  /** Offers one. The owner's e-mail leaves at once; for the staff, {@code checkoutUrl}: where to pay it first. */
  api.post('/gifts', async (req, res) => {
    const me = await giver(req, res);
    if (me.kind !== 'OWNER') return void res.status(201).json(await gifts.offerAndPay(tenantOf(req), req.body, me, back(req)));
    const { id, address } = await gifts.offer(tenantOf(req), req.body, me);
    res.status(201).json({ id, address });
  });
  /** Where to pay one that was not. */
  api.post('/gifts/:id/payment', async (req, res) => {
    res.json({ checkoutUrl: await gifts.checkout(tenantOf(req), uuid(req.params.id), await giver(req, res), bodyText(req.body?.language), back(req)) });
  });
  /** How a payment goes. */
  api.get('/gifts/payments/:order', async (req, res) => {
    res.json(await gifts.payment(tenantOf(req), uuid(req.params.order), await giver(req, res)));
  });

  /** Another link, to another address if given: the former no longer works. */
  api.post('/gifts/:id/resend', async (req, res) => {
    const { id, address, resends } = await gifts.sendAgain(tenantOf(req), uuid(req.params.id), req.body, only(await giver(req, res)));
    res.json({ id, address, resends });
  });

  /** Its link no longer works: a free one, or one not paid. */
  api.delete('/gifts/:id', async (req, res) => {
    await gifts.cancel(tenantOf(req), uuid(req.params.id), only(await giver(req, res)));
    res.status(204).end();
  });
  /** Cancels a paid one that nobody used, and gives the payment back. */
  api.post('/gifts/:id/refund', ownerOnly, async (req, res) => {
    res.json(await gifts.refund(tenantOf(req), uuid(req.params.id)));
  });
}

/** Whose a used one is; without a name, they left long ago. */
const customerOf = (g: Json) => (g.customerName ? { id: g.customer, name: g.customerName } : g.customer ? { id: g.customer, name: null, former: true } : null);
const whose = (g: Json) => ({ giver: g.giver?.name ?? null, giverKind: g.giver?.kind ?? null });
