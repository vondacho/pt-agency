import type { Request, Response, Router } from 'express';
import {
  bodyDate, bodyText, bodyUuid, plusDays, Problem, problem, publicUrl, relay, ServiceError, tenantOf, today, uuid,
} from '@pta/portal-kit';
import type { Participant } from './participant.ts';
import { paymentUnavailable, REFUSALS, type Refusal, refused, relayed } from './refusals.ts';
import type { Services } from './services.ts';
import { opens, reservedBy } from './sessions.ts';
import { descriptionsOf, namesOf, type Texts, translated } from './translations.ts';

type Json = Record<string, any>;
const KINDS = ['SUBSCRIPTION', 'PASS', 'PROGRAM', 'EXERCISES', 'DIGITAL', 'PRODUCT'];
const DURATIONS: Record<string, string> = {
  ONE_YEAR: '1 year', THREE_MONTHS: '3 months', TWO_MONTHS: '2 months', ONE_MONTH: '1 month', ONE_WEEK: '1 week',
  ONE_DAY: '1 day', ONE_SESSION: '1 session',
};
/** What pta-customer applies to an article without a duration tag. */
const DEFAULT_DURATION = '1 year';
/** Subscriptions ending within this many days are flagged. */
const EXPIRY_WARNING_DAYS = 30;
const REMEMBERED = 60_000;
/** Those the site speaks. */
const LANGUAGES = ['fr', 'en', 'es', 'pt', 'de'];
/** Why pta-invoicing does not sell it to them (409). */
const NOT_SOLD = new Set<string>(['AlreadyHeld', 'AlreadyBought', 'SoldOut', 'TrialForNewcomers'] satisfies Refusal[]);

const has = (article: Json, tag: string) => (article.profile ?? []).some((t: Json) => t.name === tag);

/**
 * A subscription, pass, programme or product on sale, shaped for participants: SUBSCRIPTION (unlimited for a period), PASS (a
 * number of sessions), PROGRAM (a programme of exercises, the customer's own once bought online), EXERCISES or DIGITAL (a
 * pack of exercises, or files and videos: bought online, opened in the customer's account) or PRODUCT (a physical
 * product, bought online and collected at the studio); what it opens.
 */
function toItem(offer: Json, sessions: Json[]): Json {
  const kind = has(offer, 'SUBSCRIPTION') ? 'SUBSCRIPTION' : has(offer, 'PROGRAM') ? 'PROGRAM'
    : has(offer, 'PASS') ? 'PASS' : has(offer, 'EXERCISES') ? 'EXERCISES' : has(offer, 'DIGITAL') ? 'DIGITAL' : 'PRODUCT';
  const base = { id: offer.id.id, kind, name: offer.name?.content, names: namesOf(offer),
    description: offer.description?.content ?? null, descriptions: descriptionsOf(offer), price: offer.price?.value ?? null };
  // what it holds, by name only: its files and links are for those who bought it
  if (kind === 'DIGITAL') {
    return { ...base, duration: null, sessions: null, opens: [], trial: false, holds: (offer.contents ?? []).map((c: Json) => String(c.title)) };
  }
  if (kind === 'PROGRAM' || kind === 'EXERCISES') return { ...base, duration: null, sessions: null, opens: [], trial: false };
  if (kind === 'PRODUCT') {
    return { ...base, duration: null, sessions: null, opens: [], trial: false, soldOut: offer.soldOut === true };
  }
  const duration = (offer.profile ?? []).map((t: Json) => DURATIONS[t.name]).find((d: string | undefined) => d) ?? DEFAULT_DURATION;
  const included = kind === 'PASS' && offer.quota != null ? offer.quota.max ?? null : null;
  const open = sessions.filter((s) => opens(offer, s));
  const opened = [...new Set(open.map((s) => s.name?.content as string))].sort();
  // the translated ones: name → its names by language
  const openNames = Object.fromEntries(open.flatMap((s) => { const names = namesOf(s); return names ? [[s.name.content, names]] : []; }));
  return { ...base, duration, sessions: included, opens: opened, openNames, trial: has(offer, 'TRIAL') };
}

export interface Named { name: string; names?: Texts }
export const UNNAMED: Named = { name: 'Subscription' };

/** Names of every subscription and pass, and of the sessions free passes are for, including those no longer on sale. */
export async function articleNames(services: Services, req: Request): Promise<Map<string, Named>> {
  try {
    const articles = await services.shopping.get<Json[]>('/articles', services.of(req, { query: { tag: ['SUBSCRIPTION', 'PASS', 'SESSION'], onSale: false } }));
    const names = new Map<string, Named>();
    for (const a of articles) if (!names.has(a.id.id)) names.set(a.id.id, { name: a.name?.content, names: namesOf(a) });
    return names;
  } catch {
    // names are a nicety: subscriptions still show without them
    return new Map();
  }
}

function payment(o: Json): Json {
  return {
    id: o.id, articleId: o.article, name: o.articleName, amount: o.amount, currency: o.currency, startDate: o.startDate,
    status: o.status, createdAt: o.createdAt, paidAt: o.paidAt, appointment: o.appointment != null, program: o.program != null,
    product: o.product === true, digital: o.digital === true, pack: o.pack != null, gift: o.gift != null, refunding: o.refunding === true, handedOverAt: o.handedOverAt,
  };
}

interface Address { streetNo?: string; zip?: string; city?: string; region?: string; country?: string }
/** Whether {@code next}, for the same article, starts by the day after {@code s} ends, and lasts longer. */
const follows = (next: Json, s: Json) => !next.offered && next.articleId.id === s.articleId.id
  && next.validity.from <= plusDays(s.validity.to, 1) && (next.validity.to == null || next.validity.to > s.validity.to);

const blank = (v: unknown) => v == null || String(v).trim() === '';
const complete = (a: Address | undefined) => a != null && !blank(a.zip) && !blank(a.city) && !blank(a.country);
const hasComma = (a: Address | undefined) => a != null
  && [a.streetNo, a.zip, a.city, a.region, a.country].some((v) => v != null && String(v).includes(','));
/** pta-customer's query parameter format: {@code street,zip,city,region,country}. */
const asParameter = (a: Address) => [a.streetNo, a.zip, a.city, a.region, a.country].map((v) => v ?? '').join(',');
function address(value: unknown): Address | undefined {
  if (value == null) return undefined;
  if (typeof value !== 'object') throw problem(400, 'The request is not valid.');
  const a = value as Json;
  return { streetNo: bodyText(a.streetNo), zip: bodyText(a.zip), city: bodyText(a.city), region: bodyText(a.region), country: bodyText(a.country) };
}

/**
 * The shop's catalogue (public), buying online, and the signed-in participant's space: their bookings, subscriptions
 * and subscription requests, their payments and their profile.
 */
export function shopRoutes(api: Router, services: Services, participantOf: (req: Request, res: Response) => Promise<Participant>,
  configuredUrl: string | undefined): void {
  const { shopping, customer, invoicing, booking } = services;
  /** whether each business (its slug) can be paid online */
  const payable = new Map<string, { available: boolean; at: number }>();

  /** The trial first, then subscriptions, passes, programmes, packs of exercises, digital and physical products; cheapest first within each kind. */
  async function catalogue(req: Request): Promise<Json[]> {
    const offers = await shopping.get<Json[]>('/articles', services.of(req, { query: { tag: KINDS, onSale: true } }));
    const sessions = await shopping.get<Json[]>('/articles', services.of(req, { query: { tag: ['SESSION'], onSale: true } }));
    // not what is sold to other businesses only; a digital product with nothing to open yet is not sold
    return offers.filter((o) => o.market?.clients !== false).filter((o) => !has(o, 'DIGITAL') || o.contents?.length).map((o) => toItem(o, sessions))
      .sort((a, b) => Number(!a.trial) - Number(!b.trial) || KINDS.indexOf(a.kind) - KINDS.indexOf(b.kind) || (a.price ?? 0) - (b.price ?? 0));
  }

  api.get('/catalogue', async (req, res) => {
    res.json(await catalogue(req).catch((f) => { throw relay(f, () => null, 'The catalogue is temporarily unavailable.'); }));
  });
  /** Whether the catalogue's items can be paid online (otherwise: requested, and confirmed by the coach); remembered a minute, for each business. */
  api.get('/catalogue/payment', async (req, res) => {
    const business = tenantOf(req);
    let known = payable.get(business);
    if (!known || known.at + REMEMBERED <= Date.now()) {
      const available = await invoicing.get<Json>('/checkouts/availability', services.of(req)).then((a) => a.available === true, () => false);
      known = { available, at: Date.now() };
      payable.set(business, known);
    }
    res.json({ online: known.available });
  });

  /** Opens a checkout; the SPA then sends the participant to {@code checkoutUrl}. */
  api.post('/me/payments', async (req, res) => {
    const id = (await participantOf(req, res)).requireLinkedFromSpa();
    const articleId = bodyUuid(req.body?.articleId);
    if (articleId == null) throw problem(400, 'Please choose a subscription.');
    const base = publicUrl(req, configuredUrl);
    const checkout = {
      customer: id, article: articleId, startDate: bodyDate(req.body.startDate), successUrl: `${base}/shop/payment?order={order}`,
      cancelUrl: `${base}/shop?payment=cancelled`, language: bodyText(req.body.language),
    };
    const order = await invoicing.post<Json>('/checkouts', services.of(req, { body: checkout })).catch((f) => {
      // pta-invoicing's reason, which may name the pass and its dates
      const code = f instanceof ServiceError && f.status === 409 ? f.code() : undefined;
      if (code && NOT_SOLD.has(code)) throw new Problem(409, f.detail() ?? REFUSALS[code as Refusal], code);
      if (f instanceof ServiceError && f.status < 500) throw relayed(f, (status) => (status === 409 ? 'SessionChanged' : status === 422 ? 'NotForThatDay' : null), '');
      throw paymentUnavailable(f, REFUSALS.PaymentUnavailable);
    });
    res.status(201).json({ id: order.id, checkoutUrl: order.checkoutUrl });
  });
  /** One of the participant's payments: its status, e.g. once back from Stripe. */
  api.get('/me/payments/:payment', async (req, res) => {
    const id = (await participantOf(req, res)).requireLinked();
    const order = uuid(req.params.payment);
    res.json(payment(await invoicing.get(`/orders/${order}`, services.of(req, { query: { customer: id } })).catch((f) => {
      throw relayed(f, (status) => (status === 404 ? 'PaymentGone' : null), 'Payments are temporarily unavailable.');
    })));
  });
  /** The participant's payments, latest first. Those never paid are left out. */
  api.get('/me/payments', async (req, res) => {
    const id = (await participantOf(req, res)).requireLinked();
    const orders = await invoicing.get<Json[]>(`/customers/${id}/orders`, services.of(req))
      .catch((f) => { throw relay(f, () => null, 'Payments are temporarily unavailable.'); });
    res.json(orders.filter((o) => !['EXPIRED', 'FAILED', 'PENDING'].includes(o.status)).map(payment));
  });

  /** Coming sessions the participant is booked on, pre-booked for or waiting for. */
  api.get('/me/bookings', async (req, res) => {
    const id = (await participantOf(req, res)).requireLinked();
    const bookings = await booking.get<Json[]>(`/participants/${id}/bookings`, services.of(req, { query: { from: today() } }))
      .catch((f) => { throw relay(f, () => null, 'Your bookings are temporarily unavailable.'); });
    res.json(await translated(services, req, bookings));
  });

  const toRequest = (r: Json, names: Map<string, Named>) => ({
    id: r.id, articleId: r.articleId, ...(names.get(r.articleId) ?? UNNAMED), requestedAt: r.requestedAt, status: r.status,
  });

  /** Current and coming subscriptions, unused free passes, and pending requests. */
  api.get('/me/subscriptions', async (req, res) => {
    const id = (await participantOf(req, res)).requireLinked();
    const day = today();
    const soon = plusDays(day, EXPIRY_WARNING_DAYS);
    const unavailable = (f: unknown) => { throw relay(f, () => null, 'Your subscriptions are temporarily unavailable.'); };
    const names = await articleNames(services, req);
    const subscriptions = await customer.get<Json[]>(`/customers/${id}/subscriptions`, services.of(req)).catch(unavailable);
    const requests = await customer.get<Json[]>(`/customers/${id}/subscription-requests`, services.of(req)).catch(unavailable);
    const reserved = subscriptions.some((s) => s.offered && s.credits) ? await reservedBy(services, req, id) : new Set<string>();
    res.json({
      subscriptions: subscriptions
        .filter((s) => (s.validity.to == null || s.validity.to >= day) && !(s.offered && !s.credits))
        .sort((a, b) => (a.validity.from < b.validity.from ? -1 : a.validity.from > b.validity.from ? 1 : 0))
        .map((s) => ({
          id: s.id.id, articleId: s.articleId.id, ...(names.get(s.articleId.id) ?? UNNAMED),
          from: s.validity.from, to: s.validity.to ?? null, sessions: s.quota?.max == null && !s.credits ? null : s.credits ?? 0,
          // a free pass always ends within the month, and is not renewed; nor is one that another follows
          offered: s.offered === true, reserved: s.offered === true && reserved.has(s.id.id), expiresSoon: !s.offered && s.validity.to != null && s.validity.to <= soon && !subscriptions.some((o) => follows(o, s)), upcoming: s.validity.from > day,
        })),
      requests: requests.filter((r) => r.status === 'PENDING').map((r) => toRequest(r, names)),
    });
  });
  /** Requests a subscription or pass of the catalogue, to be confirmed by the business. */
  api.post('/me/subscription-requests', async (req, res) => {
    const id = (await participantOf(req, res)).requireLinkedFromSpa();
    const articleId = bodyUuid(req.body?.articleId);
    if (articleId == null) throw problem(400, 'Please choose a subscription.');
    const outer = (f: unknown) => relayed(f, (status) => (status === 409 ? 'AlreadyRequested' : status === 422 ? 'NotRequestable' : null), 'Requests are temporarily unavailable.');
    const item = (await catalogue(req).catch((f) => { throw outer(f); })).find((i) => i.id === articleId);
    if (!item) throw refused(422, 'NotRequestable');
    if (item.kind === 'PROGRAM') throw refused(422, 'ProgrammeOnline');
    if (['PRODUCT', 'DIGITAL', 'EXERCISES'].includes(item.kind)) throw refused(422, 'ProductOnline');
    let request: Json;
    try {
      request = await customer.post(`/customers/${id}/subscription-requests`, services.of(req, { body: { articleId } }));
    } catch (failure) {
      // a trial refused: the participant has already been a customer (or has asked for it already)
      throw outer(item.trial ? relayed(failure, (status) => (status === 409 ? 'TrialForNewcomers' : null), 'Requests are temporarily unavailable.')
        : failure);
    }
    res.status(201).json(toRequest(request, new Map([[item.id, { name: item.name, names: item.names }]])));
  });
  /** Cancels a pending request. */
  api.delete('/me/subscription-requests/:request', async (req, res) => {
    const id = (await participantOf(req, res)).requireLinkedFromSpa();
    const request = uuid(req.params.request);
    await customer.delete(`/customers/${id}/subscription-requests/${request}`, services.of(req)).catch((f) => {
      throw relayed(f, (status) => (status === 404 ? 'RequestGone' : status === 422 ? 'RequestHandled' : null), 'Requests are temporarily unavailable.');
    });
    res.status(204).end();
  });

  // the profile, held by pta-customer
  const notFound = (status: number) => (status === 404 ? 'ProfileMissing' as const : null);
  const profileUnavailable = 'Your profile is temporarily unavailable.';
  api.get('/me/profile', async (req, res) => {
    const id = (await participantOf(req, res)).requireLinked();
    const c = await customer.get<Json>(`/customers/${id}`, services.of(req)).catch((f) => { throw relayed(f, notFound, profileUnavailable); });
    res.json({
      firstName: c.firstName?.content ?? null, lastName: c.lastName?.content ?? null, email: c.email?.address ?? null,
      phone: c.phone?.number ?? null, delivery: c.delivery ?? null, billing: c.billing ?? null,
    });
  });
  /** The language they use here: the business's e-mails to them are in it. */
  api.put('/me/language', async (req, res) => {
    const id = (await participantOf(req, res)).requireLinkedFromSpa();
    const language = bodyText(req.body?.language);
    if (language == null || !LANGUAGES.includes(language)) throw problem(400, 'Unknown language.');
    await customer.put(`/customers/${id}/language`, services.of(req, { body: { language } }))
      .catch((f) => { throw relayed(f, notFound, profileUnavailable); });
    res.status(204).end();
  });
  api.put('/me/profile/contact', async (req, res) => {
    const id = (await participantOf(req, res)).requireLinkedFromSpa();
    const email = bodyText(req.body?.email);
    const phone = bodyText(req.body?.phone);
    if (blank(email) || blank(phone)) throw refused(400, 'ContactMissing');
    await customer.patch(`/customers/${id}/connection`, services.of(req, { query: { email: email!.trim(), phone: phone!.trim() } }))
      .catch((f) => {
        throw relayed(f, (status) => (status === 400 ? 'CheckContact' : notFound(status)), profileUnavailable);
      });
    res.status(204).end();
  });
  api.put('/me/profile/address', async (req, res) => {
    const id = (await participantOf(req, res)).requireLinkedFromSpa();
    const delivery = address(req.body?.delivery);
    const billing = address(req.body?.billing);
    if (!complete(delivery)) throw refused(400, 'AddressMissing');
    if (billing != null && !complete(billing)) throw refused(400, 'BillingIncomplete');
    // pta-customer reads an address as one comma-separated parameter
    if (hasComma(delivery) || hasComma(billing)) throw refused(400, 'NoComma');
    const query = { delivery: asParameter(delivery!), billing: billing == null ? undefined : asParameter(billing) };
    await customer.patch(`/customers/${id}/location`, services.of(req, { query })).catch((f) => {
      throw relayed(f, (status) => (status === 400 ? 'CheckAddress' : notFound(status)), profileUnavailable);
    });
    res.status(204).end();
  });
}
