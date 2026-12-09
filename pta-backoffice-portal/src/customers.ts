import type { Router } from 'express';
import { optionalDate, relayDetail, text, today, uuid } from '@pta/portal-kit';
import { articleNames, compare, inBusiness, type Json, type Services } from './services.ts';

const CUSTOMERS_UNAVAILABLE = 'The customers are temporarily unavailable.';
const REQUESTS_UNAVAILABLE = 'The subscription requests are temporarily unavailable.';

interface Row {
  id: string | null;
  firstName: string | null;
  lastName: string | null;
  email: string | null;
  phone: string | null;
  city: string | null;
}

export function customerRow(c: Json): Row {
  return {
    id: c.id?.id ?? null,
    firstName: c.firstName?.content ?? null,
    lastName: c.lastName?.content ?? null,
    email: c.email?.address ?? null,
    phone: c.phone?.number ?? null,
    city: c.delivery?.city ?? null,
  };
}

const lower = (value: string | null | undefined) => (value == null ? '' : value.toLowerCase());

function matches(c: Row, needle: string): boolean {
  return lower(c.firstName).includes(needle) || lower(c.lastName).includes(needle)
    || lower(`${c.firstName ?? ''} ${c.lastName ?? ''}`).includes(needle)
    || lower(c.email).includes(needle) || lower(c.phone).replaceAll(' ', '').includes(needle.replaceAll(' ', ''));
}

function address(a: Json | null | undefined): Json | null {
  return a == null ? null : { streetNo: a.streetNo, zip: a.zip, city: a.city, region: a.region, country: a.country };
}

/** The customers (a searchable list, each with its subscriptions and requests) and the requests waiting at the desk. */
export function customerRoutes(api: Router, services: Services): void {
  const customers = services.customer;
  const relayCustomers = (f: unknown) => { throw relayDetail(f, CUSTOMERS_UNAVAILABLE); };
  const relayRequests = (f: unknown) => { throw relayDetail(f, REQUESTS_UNAVAILABLE); };

  /**
   * Customers by last and first name. {@code q} keeps those whose name, e-mail or phone contains it (ignoring case);
   * the business's customers are few enough to be filtered here.
   */
  api.get('/customers', async (req, res) => {
    const needle = (text(req.query.q) ?? '').trim().toLowerCase();
    const all = await customers.get<Json[]>('/customers', inBusiness(req)).catch(relayCustomers);
    res.json(all.map(customerRow).filter((c) => !needle || matches(c, needle))
      .sort((a, b) => compare(lower(a.lastName), lower(b.lastName)) || compare(lower(a.firstName), lower(b.firstName))));
  });

  api.get('/customers/:id', async (req, res) => {
    const id = uuid(req.params.id);
    const day = today();
    const c = await customers.get<Json>(`/customers/${id}`, inBusiness(req)).catch(relayCustomers);
    const subscriptions = await customers.get<Json[]>(`/customers/${id}/subscriptions`, inBusiness(req)).catch(relayCustomers);
    const requests = await customers.get<Json[]>(`/customers/${id}/subscription-requests`, inBusiness(req)).catch(relayCustomers);
    const names = await articleNames(services, req);
    const subscriptionRows = subscriptions.map((s) => {
      const article = s.articleId?.id ?? null;
      const from: string | null = s.validity?.from ?? null;
      const to: string | null = s.validity?.to ?? null;
      return {
        id: s.id?.id ?? null, articleId: article, articleName: names.get(article) ?? null, from, to,
        quotaMax: s.quota?.max ?? null, credits: s.credits ?? null,
        active: from != null && from <= day && (to == null || to >= day),
      };
    }).sort((a, b) => (a.from == null ? (b.from == null ? 0 : 1) : b.from == null ? -1 : compare(b.from, a.from)));
    res.json({
      id: c.id?.id ?? null,
      salutation: c.salutation ?? null,
      firstName: c.firstName?.content ?? null,
      lastName: c.lastName?.content ?? null,
      birth: c.birth?.date ?? null,
      gender: c.gender ?? null,
      email: c.email?.address ?? null,
      phone: c.phone?.number ?? null,
      delivery: address(c.delivery),
      billing: address(c.billing),
      notes: c.notes ?? null,
      subscriptions: subscriptionRows,
      requests: requests.map((r) => ({
        id: r.id, articleId: r.articleId, articleName: names.get(r.articleId) ?? null, requestedAt: r.requestedAt, status: r.status,
      })),
    });
  });

  /** The pending requests (a subscription or pass paid at the desk), oldest first. */
  api.get('/subscription-requests', async (req, res) => {
    const pending = await customers.get<Json[]>('/subscription-requests', inBusiness(req, { query: { status: 'PENDING' } }))
      .catch(relayRequests);
    const names = await articleNames(services, req);
    res.json(pending.map((r) => ({
      id: r.id, customerId: r.customerId,
      customerName: `${r.firstName ?? ''} ${r.lastName ?? ''}`.trim(), email: r.email,
      articleId: r.articleId, articleName: names.get(r.articleId) ?? null, requestedAt: r.requestedAt,
    })));
  });
  /** Confirms the request, paid at the desk: the subscription starts on {@code from} (default today). */
  api.post('/subscription-requests/:customer/:request/confirmation', async (req, res) => {
    const customer = uuid(req.params.customer);
    const request = uuid(req.params.request);
    const from = optionalDate(req.query.from);
    res.json(await customers.post(`/customers/${customer}/subscription-requests/${request}/confirmation`,
      inBusiness(req, { query: { from } })).catch(relayRequests));
  });
  /** Turns the request down (e.g. never paid). */
  api.delete('/subscription-requests/:customer/:request', async (req, res) => {
    const customer = uuid(req.params.customer);
    const request = uuid(req.params.request);
    res.json(await customers.delete(`/customers/${customer}/subscription-requests/${request}`, inBusiness(req))
      .catch(relayRequests));
  });
}
