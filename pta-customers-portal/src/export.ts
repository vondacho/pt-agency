import type { Request, Response, Router } from 'express';
import { strToU8, zipSync } from 'fflate';
import { relay, tenantOf, text, today } from '@pta/portal-kit';
import { exportPage } from './export-page.ts';
import { LANGUAGES, type Language } from './export-texts.ts';
import type { Participant } from './participant.ts';
import { refused } from './refusals.ts';
import type { Services } from './services.ts';
import { UNNAMED } from './shop.ts';
import { namesOf } from './translations.ts';

type Json = Record<string, any>;

const UNAVAILABLE = 'Your data cannot be put together right now. Please try again later.';
/** What the site itself writes about whoever signs up on it: no note of the business. */
export const SIGNED_UP_ONLINE = 'Signed up online';
/** Before anyone booked anything. */
const EVER = '2000-01-01';

/**
 * All that the business holds about a client. Each field is named here: one that a service adds later is not given away
 * by accident. Other people stay out of it, but for what the client typed about them.
 */
export type MyData = Awaited<ReturnType<typeof gather>>;

/** All of it, or a failure: a file lacking something would look complete. */
async function gather(services: Services, req: Request, id: string) {
  const { customer, booking, invoicing, shopping, training } = services;
  const of = (query?: Json) => services.of(req, query ? { query } : {});
  const who = await customer.get<Json>(`/customers/${id}`, of());
  // nobody knows any more whose this was
  if (who.closing?.erased) throw refused(403, 'NotLinked');

  const [subscriptions, requests, gifts, invitations, rewards, sessions, orders, health, programs, articles] = await Promise.all([
    customer.get<Json[]>(`/customers/${id}/subscriptions`, of()),
    customer.get<Json[]>(`/customers/${id}/subscription-requests`, of()),
    customer.get<Json[]>('/gifts', of({ giver: id })),
    customer.get<Json[]>('/invitations', of({ inviter: id })),
    customer.get<Json[]>('/rewards', of({ client: id })),
    booking.get<Json[]>(`/participants/${id}/bookings`, of({ from: EVER })),
    invoicing.get<Json[]>(`/customers/${id}/orders`, of()),
    training.get<Json[]>(`/customers/${id}/anamnesis/history`, of()),
    training.get<Json[]>('/programs', of({ customer: id })),
    shopping.get<Json[]>('/articles', of({ tag: ['SUBSCRIPTION', 'PASS', 'SESSION'], onSale: false })),
  ]);
  // a draft is its coach's, until the client is given it
  const given = await Promise.all(programs.filter((p) => p.status !== 'DRAFT').map((p) => training.get<Json>(`/programs/${p.id}`, of())));

  const byId = new Map(articles.map((a) => [a.id.id as string, a]));
  const named = (article: string) => ({ article: (byId.get(article)?.name?.content ?? UNNAMED.name) as string, articleNames: namesOf(byId.get(article)) });

  return {
    profile: {
      salutation: who.salutation, firstName: who.firstName?.content, lastName: who.lastName?.content, birth: who.birth?.date, gender: who.gender,
      email: who.email?.address, phone: who.phone?.number, delivery: address(who.delivery), billing: address(who.billing), language: who.language,
    },
    closed: who.closing ? { at: who.closing.at, by: who.closing.by } : undefined,
    subscriptions: subscriptions.map((s) => ({
      ...named(s.articleId.id), from: s.validity?.from, to: s.validity?.to, sessions: s.quota?.max, sessionsLeft: s.quota?.max == null && !s.credits ? undefined : s.credits,
      offered: s.offered === true, reward: s.reward === true,
    })),
    requests: requests.map((r) => ({ ...named(r.articleId), requestedAt: r.requestedAt, status: r.status })),
    sessions: sessions.map((s) => ({
      title: s.title, day: s.day, start: s.start, stop: s.stop, location: s.location, format: s.format, people: s.people,
      booking: s.participantBooking, bookedAt: s.bookedAt, attendance: s.attendance,
    })),
    payments: orders.map((o) => ({
      article: o.articleName, amount: o.amount / 100, currency: String(o.currency).toUpperCase(), status: o.status, createdAt: o.createdAt, paidAt: o.paidAt,
      refundedAt: o.refundedAt, startDate: o.startDate, gift: o.gift != null, handedOverAt: o.handedOverAt,
    })),
    // what became of them, never who used them
    gifts: gifts.map((g) => ({
      article: g.item?.name, address: g.address, message: g.message, language: g.language, state: g.state, createdAt: g.createdAt, sentAt: g.sentAt, expiresAt: g.expiresAt,
    })),
    invitations: invitations.map((i) => ({ address: i.address, language: i.language, state: i.state, sentAt: i.sentAt, expiresAt: i.expiresAt })),
    rewards: rewards.map((r) => ({
      source: r.source, kind: r.kind, amount: r.amount, ...(r.article ? named(r.article) : {}), ...(r.articleName ? { article: r.articleName as string } : {}),
      earnedAt: r.earnedAt, state: r.state, chooseBefore: r.chooseBefore, from: r.from, to: r.to,
    })),
    health: health.map((a) => ({
      version: a.version, submittedAt: a.submittedAt, reviewedAt: a.review?.at, goals: a.goals, level: a.level, sessionsPerWeek: a.sessionsPerWeek,
      minutesPerSession: a.minutesPerSession, equipment: a.equipment, conditions: a.conditions, injuries: a.injuries, screening: a.screening,
      medications: a.medications, notes: a.notes, consentedAt: a.consent?.at,
    })),
    programmes: given.map(({ program: p, exercises }) => ({
      title: p.title, notes: p.notes, weeks: p.weeks, start: p.start, status: p.status, updatedAt: p.updatedAt,
      sessions: (p.sessions ?? []).map((s: Json) => ({
        name: s.name, notes: s.notes,
        exercises: (s.blocks ?? []).map((b: Json) => ({
          // its name in each language; none: the library has it no more
          names: exercises?.[b.exercise]?.name, sets: b.sets, reps: b.reps, seconds: b.seconds, load: b.load, tempo: b.tempo, restSeconds: b.restSeconds, notes: b.notes,
        })),
      })),
    })),
    // that they exist, not what they say
    notes: {
      business: typeof who.notes === 'string' && who.notes.trim() !== '' && who.notes !== SIGNED_UP_ONLINE,
      coaches: health.some((a) => typeof a.review?.notes === 'string' && a.review.notes.trim() !== ''),
    },
  };
}

function address(a: Json | undefined) {
  return a == null ? undefined : { streetNo: a.streetNo, zip: a.zip, city: a.city, region: a.region, country: a.country };
}

/**
 * The participant takes away all that the business holds about them: a page to read, and the same for another service. A
 * closed account may, too. Nothing is kept here.
 */
export function exportRoutes(api: Router, services: Services, participantOf: (req: Request, res: Response) => Promise<Participant>,
  nameOf: (req: Request) => Promise<string>): void {
  api.get('/me/export', async (req, res) => {
    const id = (await participantOf(req, res)).requireLinkedFromSpa();
    const [business, data] = await Promise.all([
      nameOf(req),
      gather(services, req, id).catch((f) => { throw relay(f, () => null, UNAVAILABLE); }),
    ]);
    const asked = [text(req.query.lang), data.profile.language].find((l): l is Language => LANGUAGES.includes(l as Language)) ?? 'en';
    const at = new Date();
    const file = zipSync({
      'my-data.html': strToU8(exportPage(data, business, asked, at)),
      'my-data.json': strToU8(JSON.stringify({ format: 'operhythm/my-data', version: 1, at: at.toISOString(), business: { id: tenantOf(req), name: business }, ...data }, null, 2)),
    });
    res.set({
      'Content-Type': 'application/zip',
      'Content-Disposition': `attachment; filename="my-data-${tenantOf(req)}-${today(at)}.zip"`,
      'Cache-Control': 'no-store',
      'X-Content-Type-Options': 'nosniff',
    }).send(Buffer.from(file));
  });
}
