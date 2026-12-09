import type { Request, Response, Router } from 'express';
import {
  claim, isStatus, problem, publicUrl, relayDetail, type SignIn, TENANT_HEADER, tenantOf, text, uuid,
} from '@pta/portal-kit';
import { inBusiness, type Json, type Services } from './services.ts';

const UNAVAILABLE = 'The marketplace is temporarily unavailable.';
const PAYMENTS_UNAVAILABLE = 'Payments are temporarily unavailable.';
/** What the owner writes of a pack: the price's currency is the business's. */
const PACK = new Set(['title', 'description', 'exercises', 'price', 'status']);

/**
 * The business's online payments (its own Stripe account, Stripe Connect) and its place in the marketplace, for its
 * owner: the packs of exercises it sells and who bought them; the packs other businesses sell, bought through Stripe
 * Checkout and paid to the seller; the packs it holds.
 */
export function moneyRoutes(api: Router, services: Services, signIn: SignIn, configuredUrl: string | undefined): void {
  const { training, invoicing, tenant } = services;
  const relay = (f: unknown) => { throw relayDetail(f, UNAVAILABLE); };
  const email = async (req: Request, res: Response) => claim(await signIn.user(req, res), 'email');

  api.get('/payments', async (req, res) => {
    res.json(await invoicing.get('/payments/account', inBusiness(req))
      .catch((f) => { throw relayDetail(f, PAYMENTS_UNAVAILABLE); }));
  });
  /** Where to set up the business's Stripe account: Stripe's onboarding, back to the payments page afterwards. */
  api.post('/payments/onboarding', async (req, res) => {
    const page = `${publicUrl(req, configuredUrl)}/payments`;
    const onboarding = {
      email: await email(req, res), country: req.body?.country ?? null,
      returnUrl: `${page}?from=stripe`, refreshUrl: `${page}?expired=1`,
    };
    res.json(await invoicing.post('/payments/account/onboarding', inBusiness(req, { body: onboarding }))
      .catch((f) => { throw relayDetail(f, PAYMENTS_UNAVAILABLE); }));
  });

  /** What the owner wrote, priced in the business's currency (pta-tenant's); none when it cannot tell. */
  async function priced(req: Request): Promise<Json> {
    const pack = req.body;
    if (pack == null || typeof pack !== 'object' || Array.isArray(pack)) throw problem(400, 'The pack is required.');
    const written: Json = {};
    for (const [k, v] of Object.entries(pack)) if (PACK.has(k)) written[k] = v;
    try {
      const currency = (await tenant.get<Json>(`/tenants/${encodeURIComponent(tenantOf(req))}`)).currency;
      if (currency != null) written.currency = String(currency).toUpperCase();
    } catch {
      // unpriced then
    }
    return written;
  }

  /** Each with the name of the business in {@code field} (pta-tenant's; the slug when it cannot tell). */
  async function named(list: Json[], field: string): Promise<Json[]> {
    const slugs = [...new Set(list.map((m) => m[field]).filter((v) => v != null).map(String))];
    const names = new Map(await Promise.all(slugs.map(async (s) => {
      try {
        return [s, String((await tenant.get<Json>(`/tenants/${encodeURIComponent(s)}`)).name)] as const;
      } catch {
        return [s, s] as const;
      }
    })));
    return list.map((m) => (m[field] != null ? { ...m, [`${field}Name`]: names.get(String(m[field])) } : m));
  }

  api.get('/marketplace/packs', async (req, res) => {
    res.json(await training.get('/packs', inBusiness(req)).catch(relay));
  });
  /** Its exercises a pack may hold: those for sale. */
  api.get('/marketplace/exercises', async (req, res) => {
    res.json(await training.get('/exercises', inBusiness(req, { query: { visibility: 'FOR_SALE' } })).catch(relay));
  });
  api.post('/marketplace/packs', async (req, res) => {
    const pack = await priced(req);
    res.status(201).json(await training.post('/packs', inBusiness(req, { body: pack })).catch(relay));
  });
  api.put('/marketplace/packs/:id', async (req, res) => {
    const id = uuid(req.params.id);
    const pack = await priced(req);
    res.json(await training.put(`/packs/${id}`, inBusiness(req, { body: pack })).catch(relay));
  });
  api.delete('/marketplace/packs/:id', async (req, res) => {
    const id = uuid(req.params.id);
    await training.delete(`/packs/${id}`, inBusiness(req)).catch(relay);
    res.status(204).end();
  });
  /** Who bought its packs, with their names. */
  api.get('/marketplace/sales', async (req, res) => {
    res.json(await named(await training.get<Json[]>('/packs/sales', inBusiness(req)).catch(relay), 'buyer'));
  });
  api.get('/marketplace/offers', async (req, res) => {
    res.json(await named(await training.get<Json[]>('/marketplace/packs', inBusiness(req)).catch(relay), 'seller'));
  });
  api.get('/marketplace/licences', async (req, res) => {
    res.json(await named(await training.get<Json[]>('/licences', inBusiness(req)).catch(relay), 'seller'));
  });
  /** Where to pay for a pack: Stripe's checkout, on the seller's account; back here afterwards. */
  api.post('/marketplace/offers/:pack/buy', async (req, res) => {
    const pack = uuid(req.params.pack);
    const buyer = tenantOf(req);
    const page = `${publicUrl(req, configuredUrl)}/marketplace`;
    const found = await training.get<Json>(`/platform/packs/${pack}`, inBusiness(req)).catch(relay);
    const seller = String(found.seller);
    const checkout = {
      buyer, pack, email: await email(req, res),
      successUrl: `${page}?order={order}&seller=${seller}`, cancelUrl: `${page}?cancelled=1`, language: text(req.query.language),
    };
    const order = await invoicing.post<Json>('/checkouts/licences', { body: checkout, headers: { [TENANT_HEADER]: seller } })
      .catch((f) => {
        throw isStatus(f, 503) ? problem(503, 'This seller cannot take payments online yet.') : relayDetail(f, UNAVAILABLE);
      });
    res.json({ url: String(order.checkoutUrl) });
  });
  /** The order of a pack it bought (back from the checkout): pending, paid, held (ACTIVATED)… */
  api.get('/marketplace/orders/:id', async (req, res) => {
    const id = uuid(req.params.id);
    const seller = text(req.query.seller);
    if (seller == null || !seller.trim()) throw problem(400, 'The seller is required.');
    const order = await invoicing.get<Json>(`/orders/${id}`, { query: { buyer: tenantOf(req) }, headers: { [TENANT_HEADER]: seller } })
      .catch(relay);
    const kept: Json = {};
    for (const k of ['id', 'status', 'articleName', 'amount', 'currency']) kept[k] = order[k] ?? null;
    res.json(kept);
  });
}
