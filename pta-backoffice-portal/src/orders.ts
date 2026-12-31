import type { Router } from 'express';
import { relayDetail, uuid } from '@pta/portal-kit';
import { type FormerClients, isNobody } from './former.ts';
import { inBusiness, type Json, named, type Services } from './services.ts';

/** A gift paid by a coach or the staff: pta-invoicing derives its payer's id from their account (a UUID made from a name, version 3). */
const paidWithAccount = (payer: string) => payer[14] === '3';

const UNAVAILABLE = 'The orders are temporarily unavailable.';

/** The products customers and other businesses paid online (pta-invoicing's orders), to be handed over at the studio. */
export function orderRoutes(api: Router, services: Services, former: FormerClients): void {
  const invoicing = services.invoicing;
  const relay = (f: unknown) => { throw relayDetail(f, UNAVAILABLE); };

  /** Those not handed over yet, oldest first, with who bought them. */
  api.get('/orders/to-collect', async (req, res) => {
    const orders = await named(services, await invoicing.get<Json[]>('/orders/to-collect', inBusiness(req)).catch(relay), 'buyer');
    // a nicety: without the customers, the orders still show
    const customers = orders.length === 0 ? [] : await services.customer.get<Json[]>('/customers', inBusiness(req)).catch(() => []);
    const byId = new Map(customers.map((c) => [c.id?.id, c]));
    const owner = await former.isOwner(req, res);
    res.json(orders.map((o) => {
      const known = byId.get(o.customer);
      const gone = isNobody(known, owner);
      const c = gone ? undefined : known;
      return {
        ...(gone ? { former: true } : {}),
        // another business, which has no page among the customers
        id: o.id, customerId: o.buyer != null ? null : o.customer,
        customerName: o.buyer != null ? o.buyerName : `${c?.firstName?.content ?? ''} ${c?.lastName?.content ?? ''}`.trim() || null, email: c?.email?.address ?? null,
        articleName: o.articleName, amount: o.amount, currency: o.currency, paidAt: o.paidAt,
      };
    }));
  });
  /** What was paid online, refunded since or not, the latest first (at most the 200 latest), with who paid. The owner's only: see app.ts. */
  api.get('/payments/received', async (req, res) => {
    const orders = await named(services, await invoicing.get<Json[]>('/payments', inBusiness(req))
      .catch((f) => { throw relayDetail(f, 'The payments are temporarily unavailable.'); }), 'buyer');
    // a nicety: without the customers, the payments still show
    const customers = orders.length === 0 ? [] : await services.customer.get<Json[]>('/customers', inBusiness(req)).catch(() => []);
    const byId = new Map(customers.map((c) => [c.id?.id, c]));
    res.json(orders.map((o) => {
      const c = byId.get(o.customer);
      return {
        id: o.id, paidAt: o.paidAt,
        // a client who has a page; another business, a coach and the staff have none
        customerId: c ? o.customer : null,
        ...(isNobody(c, true) ? { former: true } : {}),
        payer: o.buyer != null ? o.buyerName : (c && `${c.firstName?.content ?? ''} ${c.lastName?.content ?? ''}`.trim()) || null,
        team: o.gift != null && paidWithAccount(o.customer),
        articleName: o.articleName, amount: o.amount, currency: o.currency,
        state: o.status === 'REFUNDED' ? 'REFUNDED' : o.refunding ? 'REFUNDING' : 'PAID', refundedAt: o.refundedAt ?? null,
      };
    }));
  });
  /** The customer took their product. */
  api.post('/orders/:id/hand-over', async (req, res) => {
    const id = uuid(req.params.id);
    await invoicing.post(`/orders/${id}/hand-over`, inBusiness(req)).catch(relay);
    res.status(204).end();
  });
}
