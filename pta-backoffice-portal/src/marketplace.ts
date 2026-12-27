import type { Request, Response, Router } from 'express';
import {
  bodyNumber, claim, isStatus, problem, publicUrl, relayDetail, type SignIn, TENANT_HEADER, tenantOf, text, today, uuid,
} from '@pta/portal-kit';
import { sendFile } from './files.ts';
import { articleView } from './shop.ts';
import { compareIgnoringCase, inBusiness, type Json, named, type Services } from './services.ts';

const UNAVAILABLE = 'The marketplace is temporarily unavailable.';
const PAYMENTS_UNAVAILABLE = 'Payments are temporarily unavailable.';
/** What the owner writes of a pack: the price's currency is the business's. */
const PACK = new Set(['title', 'description', 'exercises', 'price', 'status']);

const KINDS = ['EXERCISES', 'DIGITAL', 'PRODUCT'];
/** Reading a large file from the seller's shop, in milliseconds. */
const FILE_TIMEOUT = 60_000;

/** To whom something is offered: on sale or not, at which price. */
interface Offered {
  on: boolean;
  price: number | null;
}

function offered(value: unknown): Offered {
  const v = (value ?? {}) as Json;
  const price = bodyNumber(v.price) ?? null;
  if (typeof v.on !== 'boolean') throw problem(400, 'The offer is not valid.');
  if (v.on && !(price != null && price > 0)) throw problem(400, 'What is on sale needs a price.');
  return { on: v.on, price };
}

/**
 * The business's online payments (its own Stripe account, Stripe Connect) and its place in the marketplace, for its
 * owner: what it sells (packs of exercises, digital and physical products), to its customers and to other businesses,
 * each at a price; what other businesses sell, bought through Stripe Checkout and paid to the seller; what it bought.
 */
export function moneyRoutes(api: Router, services: Services, signIn: SignIn, configuredUrl: string | undefined): void {
  const { training, invoicing, tenant, shopping, booking } = services;
  const relay = (f: unknown) => { throw relayDetail(f, UNAVAILABLE); };
  const noPayment = (f: unknown) => {
    throw isStatus(f, 503) ? problem(503, 'This seller cannot take payments online yet.') : relayDetail(f, UNAVAILABLE);
  };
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
    const day = today();
    if ((await articles(req)).some((a) => a.pack === id && onSale(a, day))) throw problem(409, 'This pack is in your shop: take it off sale first.');
    await training.delete(`/packs/${id}`, inBusiness(req)).catch(relay);
    res.status(204).end();
  });

  // what the business sells: a pack is pta-training's (its price for businesses too), sold to customers by an article
  // of the shop; a digital or physical product is an article, with both prices

  const articles = (req: Request) => shopping.get<Json[]>('/articles', inBusiness(req, { query: { tag: KINDS } })).catch(relay);
  const onSale = (a: Json, day: string) => { const v = articleView(a, day); return v.onSale === true && v.clients === true; };
  const kindOf = (a: Json) => KINDS.find((k) => (a.profile ?? []).some((t: Json) => t.name === k))!;
  /** The article selling the pack to customers: the one on sale, if any. */
  const sellerOf = (pack: unknown, all: Json[], day: string) => {
    const of = all.filter((a) => a.pack === pack);
    return of.find((a) => onSale(a, day)) ?? of[0];
  };

  api.get('/marketplace/selling', async (req, res) => {
    const day = today();
    const [all, packs] = await Promise.all([articles(req), training.get<Json[]>('/packs', inBusiness(req)).catch(relay)]);
    const items = packs.map((p) => {
      const a = sellerOf(p.id, all, day);
      return {
        kind: 'EXERCISES', id: p.id, article: a?.id?.id ?? null, names: p.title ?? {}, count: p.exercises?.length ?? 0, soldOut: false,
        clients: { on: a != null && onSale(a, day), price: a?.price?.value ?? null },
        businesses: { on: p.status === 'PUBLISHED', price: p.price ?? null },
      };
    }).concat(all.filter((a) => kindOf(a) !== 'EXERCISES').map((a) => {
      const v = articleView(a, day);
      return {
        kind: kindOf(a), id: v.id, article: v.id, name: v.name, names: translated(a), count: v.contents.length, soldOut: v.soldOut,
        clients: { on: v.onSale && v.clients, price: v.price },
        businesses: { on: v.onSale && v.businessPrice != null, price: v.businessPrice },
      };
    }));
    const name = (i: Json) => String(i.name ?? i.names.en ?? Object.values(i.names)[0] ?? '');
    res.json(items.sort((a, b) => KINDS.indexOf(a.kind) - KINDS.indexOf(b.kind) || compareIgnoringCase(name(a), name(b))));
  });

  /** The article as the shop has it, offered so: on sale again from today when it was closed. */
  const changed = (a: Json, clients: Offered, businesses: Offered): Json => {
    const day = today();
    const { id: _id, contents: _contents, ...kept } = a;
    const closed = !articleView(a, day).onSale;
    return {
      ...kept,
      price: { value: clients.price ?? a.price?.value ?? 0 },
      validity: closed && (clients.on || businesses.on) ? { from: day, to: null } : a.validity,
      market: { clients: clients.on, businessPrice: businesses.on ? businesses.price : null },
    };
  };

  /** Offers a product, a digital product or a pack to the business's customers, to other businesses, both or none. */
  api.put('/marketplace/selling/:kind/:id', async (req, res) => {
    const id = uuid(req.params.id);
    const kind = String(req.params.kind);
    if (!KINDS.includes(kind)) throw problem(404, 'No such product.');
    const clients = offered(req.body?.clients);
    const businesses = offered(req.body?.businesses);
    if (kind !== 'EXERCISES') {
      const a = await shopping.get<Json>(`/articles/${id}`, inBusiness(req)).catch(relay);
      if (kindOf(a) !== kind) throw problem(404, 'No such product.');
      await shopping.put(`/articles/${id}`, inBusiness(req, { body: changed(a, clients, businesses) })).catch(relay);
      return void res.status(204).end();
    }
    const [pack, all, business] = await Promise.all([
      training.get<Json>(`/packs/${id}`, inBusiness(req)).catch(relay), articles(req),
      tenant.get<Json>(`/tenants/${encodeURIComponent(tenantOf(req))}`).catch(relay)]);
    if ((clients.on || businesses.on) && !pack.exercises?.length) throw problem(422, 'This pack holds no exercise yet.');
    await training.put(`/packs/${id}`, inBusiness(req, { body: {
      title: pack.title, description: pack.description, exercises: pack.exercises, price: businesses.price ?? pack.price ?? null,
      currency: String(business.currency ?? pack.currency ?? '').toUpperCase() || null,
      status: businesses.on ? 'PUBLISHED' : pack.status === 'PUBLISHED' ? 'WITHDRAWN' : pack.status,
    } })).catch(relay);
    const none = { on: false, price: null };
    const article = sellerOf(id, all, today());
    if (article != null) {
      await shopping.put(`/articles/${article.id?.id}`, inBusiness(req, { body: changed(article, clients, none) })).catch(relay);
    } else if (clients.on) {
      await shopping.post('/articles', inBusiness(req, { body: articleOf(pack, clients.price!, String(business.defaultLanguage ?? 'en')) })).catch(relay);
    }
    res.status(204).end();
  });

  /** Who among the other businesses bought what, with their names, the latest first. */
  api.get('/marketplace/sales', async (req, res) => {
    const [packs, orders] = await Promise.all([
      training.get<Json[]>('/packs/sales', inBusiness(req)).catch(relay),
      invoicing.get<Json[]>('/orders', inBusiness(req, { query: { status: 'ACTIVATED' } })).catch(relay)]);
    const sales = packs.map((s): Json => ({ order: s.order, buyer: s.buyer, names: s.title ?? {}, at: s.at }))
      .concat(orders.filter((o) => o.buyer != null && (o.product || o.digital))
        .map((o) => ({ order: o.id, buyer: o.buyer, name: o.articleName, names: {}, at: o.paidAt })));
    res.json(await named(services, sales.sort((a, b) => String(b.at).localeCompare(String(a.at))), 'buyer'));
  });

  // what other businesses sell

  /** Their products and digital products, each with its seller's currency, and whether the business has it already. */
  api.get('/marketplace/products', async (req, res) => {
    const [offers, bought] = await Promise.all([shopping.get<Json[]>('/articles/offers', inBusiness(req)).catch(relay), purchases(req)]);
    const mine = new Set(bought.filter((p) => p.order.digital).map((p) => p.order.article));
    const currencies = new Map(await Promise.all([...new Set(offers.map((o) => String(o.seller)))].map(async (s) =>
      [s, await tenant.get<Json>(`/tenants/${encodeURIComponent(s)}`).then((t) => t.currency ?? null, () => null)] as const)));
    res.json((await named(services, offers, 'seller')).map((o) => ({
      kind: o.digital ? 'DIGITAL' : 'PRODUCT', id: o.id, seller: o.seller, sellerName: o.sellerName, name: o.name, names: translated(o),
      description: o.description, descriptions: translated(o, 'description'), price: o.price, currency: currencies.get(String(o.seller)),
      soldOut: o.soldOut === true, holds: o.holds ?? [], held: mine.has(o.id),
    })));
  });
  /** Where to pay for one of them: Stripe's checkout, on the seller's account; back here afterwards. */
  api.post('/marketplace/products/:article/buy', async (req, res) => {
    const article = uuid(req.params.article);
    const offer = (await shopping.get<Json[]>('/articles/offers', inBusiness(req)).catch(relay)).find((o) => o.id === article);
    if (offer == null) throw problem(404, 'This product is no longer offered.');
    const seller = String(offer.seller);
    const page = `${publicUrl(req, configuredUrl)}/marketplace`;
    const checkout = {
      buyer: tenantOf(req), article, email: await email(req, res),
      successUrl: `${page}?order={order}&seller=${seller}`, cancelUrl: `${page}?cancelled=1`, language: text(req.query.language),
    };
    const order = await invoicing.post<Json>('/checkouts/businesses', { body: checkout, headers: { [TENANT_HEADER]: seller } }).catch(noPayment);
    res.json({ url: String(order.checkoutUrl) });
  });

  /** The products and digital products the business paid other businesses for: {seller, order}, the latest first. */
  const purchases = (req: Request) => invoicing.get<Json[]>('/purchases', inBusiness(req)).catch(relay);
  const ofSeller = (seller: string, more = {}) => ({ headers: { [TENANT_HEADER]: seller }, ...more });

  /** Each with what to open, or where the seller's studio is while it is still to be collected. */
  api.get('/marketplace/purchases', async (req, res) => {
    const bought = await purchases(req);
    const list = await Promise.all(bought.map(async ({ seller, order }): Promise<Json> => {
      const digital = order.digital === true;
      const waiting = !digital && order.handedOverAt == null;
      // niceties: without them, the purchase still shows
      const article = digital ? await shopping.get<Json>(`/articles/${order.article}`, ofSeller(seller)).catch(() => null) : null;
      const venues = waiting ? await booking.get<Json[]>('/venues', ofSeller(seller)).catch(() => []) : [];
      return {
        order: order.id, seller, article: order.article, kind: digital ? 'DIGITAL' : 'PRODUCT', name: order.articleName, names: translated(article),
        at: order.paidAt, handedOverAt: order.handedOverAt ?? null,
        contents: (article?.contents ?? []).map((c: Json) => ({ id: c.id, title: c.title, url: c.url })),
        venues: venues.map((v) => ({ name: v.name, address: v.address ?? null })),
      };
    }));
    res.json(await named(services, list, 'seller'));
  });
  /** A file of a digital product it bought; any other is not the business's to open. */
  api.get('/marketplace/purchases/:article/files/:content', async (req, res) => {
    const article = uuid(req.params.article);
    const content = uuid(req.params.content);
    const bought = (await purchases(req)).find((p) => p.order.article === article && p.order.digital && p.order.status === 'ACTIVATED');
    if (bought == null) throw problem(404, 'No such file.');
    const file = (await shopping.get<Json>(`/articles/${article}`, ofSeller(bought.seller)).catch(relay)).contents?.find((c: Json) => c.id === content);
    if (file == null) throw problem(404, 'No such file.');
    sendFile(req, res, await shopping.bytes(`/articles/${article}/contents/${content}`, ofSeller(bought.seller, { timeout: FILE_TIMEOUT })).catch(relay), file.fileName);
  });
  api.get('/marketplace/offers', async (req, res) => {
    res.json(await named(services, await training.get<Json[]>('/marketplace/packs', inBusiness(req)).catch(relay), 'seller'));
  });
  api.get('/marketplace/licences', async (req, res) => {
    res.json(await named(services, await training.get<Json[]>('/licences', inBusiness(req)).catch(relay), 'seller'));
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
    const order = await invoicing.post<Json>('/checkouts/licences', { body: checkout, headers: { [TENANT_HEADER]: seller } }).catch(noPayment);
    res.json({ url: String(order.checkoutUrl) });
  });
  /** The order of what it bought (back from the checkout): pending, paid, its own (ACTIVATED)… */
  api.get('/marketplace/orders/:id', async (req, res) => {
    const id = uuid(req.params.id);
    const seller = text(req.query.seller);
    if (seller == null || !seller.trim()) throw problem(400, 'The seller is required.');
    const order = await invoicing.get<Json>(`/orders/${id}`, { query: { buyer: tenantOf(req) }, headers: { [TENANT_HEADER]: seller } })
      .catch(relay);
    const kept: Json = {};
    for (const k of ['id', 'status', 'articleName', 'amount', 'currency', 'product', 'digital']) kept[k] = order[k] ?? null;
    res.json(kept);
  });
}

/** An article's names (or descriptions) in the languages it is translated into. */
function translated(article: Json | null, word = 'name'): Json {
  return Object.fromEntries(Object.entries((article?.translations ?? {}) as Json).filter(([, t]) => t?.[word]).map(([l, t]) => [l, t[word]]));
}

/** The article selling the pack to the business's customers, in its words: its main ones in the site's language. */
function articleOf(pack: Json, price: number, language: string): Json {
  const titles = (pack.title ?? {}) as Json;
  const main = [language, 'en', ...Object.keys(titles)].find((l) => titles[l]?.trim());
  if (main == null) throw problem(422, 'Give the pack a title first.');
  const descriptions = (pack.description ?? {}) as Json;
  const others = Object.keys(titles).filter((l) => l !== main && titles[l]?.trim());
  return {
    name: { content: titles[main].trim() }, description: { content: descriptions[main]?.trim() || titles[main].trim() },
    validity: { from: today(), to: null }, price: { value: price }, profile: [{ name: 'EXERCISES' }], grants: [], pack: pack.id,
    translations: Object.fromEntries(others.map((l) => [l, { name: titles[l], description: descriptions[l] ?? null }])),
  };
}
