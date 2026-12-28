import { brand } from '../brand/brand';
import { locale } from '../i18n/i18n';
import { Texts } from '../i18n/translated';

/** A subscription, pass, programme, pack of exercises or product of the shop's catalogue, as served by `GET /api/catalogue`. */
export interface CatalogueItem {
  id: string;
  /** SUBSCRIPTION: unlimited for a period · PASS: a number of sessions · PROGRAM: a programme, bought online
   * · EXERCISES, DIGITAL: a pack of exercises, or files and videos, bought online and opened in "My purchases"
   * · PRODUCT: a physical product, bought online and collected at the studio */
  kind: 'SUBSCRIPTION' | 'PASS' | 'PROGRAM' | 'EXERCISES' | 'DIGITAL' | 'PRODUCT';
  name: string;
  /** in the languages it is translated in */
  names?: Texts;
  description?: string;
  descriptions?: Texts;
  price?: number;
  /** e.g. "1 month"; absent for a programme or a product */
  duration?: string | null;
  /** Sessions included, absent when unlimited. */
  sessions?: number;
  /** Sessions it gives access to, e.g. "Bootcamp". */
  opens: string[];
  /** Those sessions' names in the languages they are translated in, by name. */
  openNames?: Record<string, Texts>;
  /** A pass to try the business: for newcomers only. */
  trial?: boolean;
  /** What a digital product holds: its files' and videos' titles. */
  holds?: string[];
  /** A product none is left of for now. */
  soldOut?: boolean;
}

export interface MySubscription {
  id: string;
  articleId: string;
  name: string;
  names?: Texts;
  /** ISO dates */
  from: string;
  to?: string;
  sessions?: number;
  /** a free pass the business gave: one session of the article, named after it */
  offered?: boolean;
  /** that pass is reserved by a booking to come */
  reserved?: boolean;
  expiresSoon: boolean;
  upcoming: boolean;
}

export interface MyRequest {
  id: string;
  articleId: string;
  name: string;
  names?: Texts;
  requestedAt: string;
  status: 'PENDING' | 'CONFIRMED' | 'CANCELLED';
}

export interface MySubscriptions {
  subscriptions: MySubscription[];
  requests: MyRequest[];
}

export interface Address {
  streetNo?: string;
  zip?: string;
  city?: string;
  region?: string;
  country?: string;
}

export interface Profile {
  firstName?: string;
  lastName?: string;
  email?: string;
  phone?: string;
  delivery?: Address;
  billing?: Address;
}

/** What the shop offers for an article, given the participant's subscriptions and requests. */
export type Offer =
  | { kind: 'sign-in' }
  | { kind: 'not-linked' }
  | { kind: 'request' }
  | { kind: 'requested'; request: MyRequest }
  | { kind: 'owned'; until?: string };

export function offerFor(item: CatalogueItem, me: { authenticated: boolean; linked: boolean }, mine: MySubscriptions): Offer {
  if (!me.authenticated) return { kind: 'sign-in' };
  if (!me.linked) return { kind: 'not-linked' };
  const request = mine.requests.find(r => r.articleId === item.id && r.status === 'PENDING');
  if (request) return { kind: 'requested', request };
  // a pass used up, though still valid, can be bought again
  const owned = mine.subscriptions.find(s => s.articleId === item.id && !s.expiresSoon && s.sessions !== 0);
  if (owned) return { kind: 'owned', until: owned.to };
  return { kind: 'request' };
}

/** `2027-11-12` → `12 Nov 2027` (in the current language) */
export function shortDate(isoDate: string): string {
  const [year, month, day] = isoDate.slice(0, 10).split('-').map(Number);
  return new Intl.DateTimeFormat(locale(), { day: 'numeric', month: 'short', year: 'numeric' }).format(new Date(year, month - 1, day));
}

/** A catalogue price, in the instance's currency and the current language, e.g. `CHF 139` or `139 €`. */
export function price(value?: number): string {
  return value == null
    ? ''
    : new Intl.NumberFormat(locale(), { style: 'currency', currency: brand().currency, minimumFractionDigits: 0, maximumFractionDigits: 2 }).format(value);
}
