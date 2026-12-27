import type { Router } from 'express';
import { relayDetail, uuid } from '@pta/portal-kit';
import { inBusiness, type Json, named, type Services } from './services.ts';

const UNAVAILABLE = 'The orders are temporarily unavailable.';

/** The products customers and other businesses paid online (pta-invoicing's orders), to be handed over at the studio. */
export function orderRoutes(api: Router, services: Services): void {
  const invoicing = services.invoicing;
  const relay = (f: unknown) => { throw relayDetail(f, UNAVAILABLE); };

  /** Those not handed over yet, oldest first, with who bought them. */
  api.get('/orders/to-collect', async (req, res) => {
    const orders = await named(services, await invoicing.get<Json[]>('/orders/to-collect', inBusiness(req)).catch(relay), 'buyer');
    // a nicety: without the customers, the orders still show
    const customers = orders.length === 0 ? [] : await services.customer.get<Json[]>('/customers', inBusiness(req)).catch(() => []);
    const byId = new Map(customers.map((c) => [c.id?.id, c]));
    res.json(orders.map((o) => {
      const c = byId.get(o.customer);
      return {
        // another business, which has no page among the customers
        id: o.id, customerId: o.buyer != null ? null : o.customer,
        customerName: o.buyer != null ? o.buyerName : `${c?.firstName?.content ?? ''} ${c?.lastName?.content ?? ''}`.trim() || null, email: c?.email?.address ?? null,
        articleName: o.articleName, amount: o.amount, currency: o.currency, paidAt: o.paidAt,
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
