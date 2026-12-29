import { log } from './log.ts';
import { bodyText, bodyUuid } from './portal.ts';
import { isStatus, type Problem, problem, relayDetail, ServiceError } from './problems.ts';
import type { Service } from './services.ts';

type Json = Record<string, any>;

const UNAVAILABLE = 'The gifts are temporarily unavailable.';

/** Who offers: always the person signed in, never what a request says. */
export interface Giver {
  kind: 'OWNER' | 'STAFF' | 'COACH' | 'CUSTOMER';
  /** a customer's id, or the account's */
  id: string;
  /** their first name, for the e-mail; none for a customer, whose name the business knows */
  name?: string;
  /** to pre-fill the payment page; none for a customer */
  email?: string;
}

/** Where the payment page sends the giver back: {order} becomes the order's id. */
export interface Back {
  successUrl: string;
  cancelUrl: string;
}

/**
 * Passes and subscriptions offered by e-mail (pta-customer's gifts), and their payment (pta-invoicing): the owner's are
 * free, anyone else pays theirs. Every call is in the business {@code tenant}.
 */
export class Gifts {
  constructor(
    private readonly customers: Service,
    private readonly invoicing: Service,
  ) {}

  /**
   * Why the giver cannot offer; null when they can. Only the owner can without online payments: NO_PAYMENT, or
   * PAYMENT_UNAVAILABLE when pta-invoicing does not say whether there are any.
   */
  async obstacle(tenant: string, kind: Giver['kind']): Promise<string | null> {
    const [{ obstacle }, payment] = await Promise.all([
      this.customers.get<Json>('/gifts/availability', { tenant }).catch(refused) as Promise<Json>,
      kind === 'OWNER' ? null : this.invoicing.get<Json>('/checkouts/availability', { tenant }).then((a) => (a.available === true ? null : 'NO_PAYMENT'), (f) => {
        log.warn(`gifts without knowing whether they can be paid: ${String(f)}`);
        return 'PAYMENT_UNAVAILABLE';
      }),
    ]);
    return obstacle ?? payment;
  }

  /** The gifts, the latest first, with what became of their payments. {@code giver}: only theirs; none: everyone's. */
  async list(tenant: string, giver?: string): Promise<{ gift: Json; view: Json }[]> {
    const [gifts, orders] = await Promise.all([
      this.customers.get<Json[]>('/gifts', { tenant, query: { giver } }).catch(refused) as Promise<Json[]>,
      this.orders(tenant),
    ]);
    return gifts.map((gift) => ({ gift, view: view(gift, orders) }));
  }

  /** Offers what the request's body says: sent at once for the owner, once paid for anyone else. */
  async offer(tenant: string, body: Json | undefined, giver: Giver): Promise<Json> {
    const address = bodyText(body?.address)?.trim();
    if (!address) throw problem(400, 'Please give an e-mail address.', 'InvalidAddress');
    const article = bodyUuid(body?.article);
    if (!article) throw problem(400, 'Please choose what to offer.');
    const gift = {
      address, language: bodyText(body?.language), message: bodyText(body?.message), article,
      giver: { kind: giver.kind, id: giver.id, name: giver.name },
    };
    return this.customers.post<Json>('/gifts', { tenant, body: gift }).catch(refused);
  }

  /** The page where the giver pays their gift: the one still open for it, else a new one. */
  async checkout(tenant: string, id: string, giver: Giver, language: string | undefined, back: Back): Promise<string> {
    const body = { gift: id, giver: giver.id, email: giver.email, language, ...back };
    return String((await this.invoicing.post<Json>('/checkouts/gifts', { tenant, body }).catch(unpaid) as Json).checkoutUrl);
  }

  /** Offers, then where to pay; no {@code checkoutUrl} when that page could not be opened: the gift waits, to be paid later. */
  async offerAndPay(tenant: string, body: Json | undefined, giver: Giver, back: Back): Promise<{ id: string; checkoutUrl?: string }> {
    const { id } = await this.offer(tenant, body, giver);
    const checkoutUrl = await this.checkout(tenant, id, giver, bodyText(body?.language), back).catch((f) => {
      log.warn(`gift ${id}: no payment page: ${String(f)}`);
      return undefined;
    });
    return { id, checkoutUrl };
  }

  /** Another link, to another address if the body gives one. {@code giver}: only one of theirs. */
  async sendAgain(tenant: string, id: string, body: Json | undefined, giver?: string): Promise<Json> {
    return this.customers.post<Json>(`/gifts/${id}/resend`, { tenant, query: { giver }, body: { address: bodyText(body?.address)?.trim() } })
      .then((gift) => view(gift, undefined), refused);
  }

  /** Its link no longer works. {@code giver}: only one of theirs, not paid; none: any, paid ones being refunded instead. */
  async cancel(tenant: string, id: string, giver?: string): Promise<void> {
    if (!giver && (await this.customers.get<Json>(`/gifts/${id}`, { tenant }).catch(refused) as Json).payment) {
      throw problem(409, 'This gift is paid: refund it instead.', 'GiftPaid');
    }
    await this.customers.delete(`/gifts/${id}`, { tenant, query: { giver } }).catch(refused);
  }

  /** Cancels a paid gift nobody used, and gives its payment back (the owner's to decide): what was refunded. */
  async refund(tenant: string, id: string): Promise<{ amount: number; currency: string }> {
    const orders = (await this.invoicing.get<Json[]>('/orders/gifts', { tenant }).catch(refused) as Json[]).filter((o) => o.gift === id);
    const order = orders.find(live) ?? orders[0];
    if (!order) throw problem(404, 'This gift was not paid.');
    const { amount, currency } = await this.invoicing.post<Json>(`/orders/${order.id}/gift-refund`, { tenant }).catch(refused) as Json;
    return { amount, currency };
  }

  /** How a payment by a coach or a staff member goes, once back from the payment page. */
  async payment(tenant: string, order: string, giver: Giver): Promise<{ status: string }> {
    const { status } = await this.invoicing.get<Json>(`/orders/${order}`, { tenant, query: { account: giver.id } }).catch(refused) as Json;
    return { status };
  }

  /** The gifts' payments; undefined when they cannot be read: the gifts still show. */
  private orders(tenant: string): Promise<Json[] | undefined> {
    return this.invoicing.get<Json[]>('/orders/gifts', { tenant }).catch((f) => {
      log.warn(`gifts without their payments: ${String(f)}`);
      return undefined;
    });
  }
}

/** The subscriptions and passes that can be offered and paid: on sale to customers, for a price, but trials. */
export function giftable(articles: Json[]): { id: string; name: string; price: number }[] {
  const has = (a: Json, tag: string) => (a.profile ?? []).some((t: Json) => t.name === tag);
  return articles
    .filter((a) => (has(a, 'SUBSCRIPTION') || has(a, 'PASS')) && !has(a, 'TRIAL') && !has(a, 'PROGRAM') && a.market?.clients !== false && a.price?.value > 0)
    .map((a) => ({ id: a.id.id, name: a.name.content, price: a.price.value }));
}

const live = (o: Json) => o.status === 'PAID' || o.status === 'ACTIVATED';

/**
 * A gift as its giver sees it: never who used it. {@code state}: pta-customer's, or SENDING (paid, its e-mail on the
 * way) or REFUNDED. {@code refundable}: paid, not used, and its payment not given back yet.
 */
function view(gift: Json, orders: Json[] | undefined): Json {
  const mine = (orders ?? []).filter((o) => o.gift === gift.id);
  const order = mine.find((o) => o.id === gift.payment) ?? mine.find(live) ?? mine[0];
  let state = gift.state;
  if (state === 'CANCELLED' && order?.status === 'REFUNDED') state = 'REFUNDED';
  if ((state === 'UNPAID' && order && live(order)) || (state === 'SENT' && gift.payment && gift.mailed === false)) state = 'SENDING';
  return {
    id: gift.id, address: gift.address ?? null, language: gift.language, article: gift.item?.name ?? null,
    createdAt: gift.createdAt, expiresAt: gift.expiresAt ?? null, state, resends: state === 'SENT' ? gift.resends : 0,
    amount: order?.amount ?? null, currency: order?.currency ?? null,
    refundable: order != null && live(order) && ['SENT', 'SENDING', 'CANCELLED'].includes(state),
  };
}

/** A refusal keeps the service's words and code; an address it cannot read has a plainer one. */
function refused(failure: unknown): never {
  if (failure instanceof ServiceError && failure.status < 500) {
    if (failure.status === 400 && failure.code() !== 'GiftMessageInvalid') throw problem(400, 'This is not a valid e-mail address.', 'InvalidAddress');
    throw problem(failure.status, (relayDetail(failure, UNAVAILABLE) as Problem).message, failure.code());
  }
  const answer = relayDetail(failure, UNAVAILABLE);
  // a link that did not leave: the code says so
  throw failure instanceof ServiceError ? problem(answer.status, answer.detail, failure.code()) : answer;
}

function unpaid(failure: unknown): never {
  if (isStatus(failure, 503)) throw problem(503, 'Online payment is not available.', 'NoPayment');
  if (failure instanceof ServiceError && failure.status === 400) throw relayDetail(failure, UNAVAILABLE);
  return refused(failure);
}
