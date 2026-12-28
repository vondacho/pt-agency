import type { Request, Response, Router } from 'express';
import {
  bodyNumber, bodyText, bodyUuid, optionalDate, optionalUuid, isStatus, Problem, problem, publicUrl, relay, ServiceError, text, uuid,
} from '@pta/portal-kit';
import type { Participant } from './participant.ts';
import { paymentUnavailable, REFUSALS, refused, relayed } from './refusals.ts';
import type { Services } from './services.ts';
import { courseTextsOf, descriptionsOf, namesOf, translated, withTitles } from './translations.ts';

type Json = Record<string, any>;
const FORMATS = new Set(['HOME', 'REMOTE', 'GYM']);
const APPOINTMENTS_UNAVAILABLE = 'Appointments are temporarily unavailable.';
/** What pta-booking may refuse, said to the participant (the SPA says it in their language from the code). */
const APPOINTMENT_REFUSALS: Record<string, string> = {
  SlotNotFree: 'This slot was just taken: please choose another one.',
  NoActiveSubscription: 'You need a pass giving access to this service: buy one in the shop.',
  FreePassReserved: REFUSALS.FreePassReserved,
  OutsideHomeArea: 'Home sessions are not offered at this postcode.',
  AddressNeeded: 'Please give the address of the session, with its postcode.',
  VenueNeeded: 'Please choose the gym.',
  TooManyPeople: 'Too many people for this service.',
  FormatNotOffered: 'This service is not offered in that format.',
};
const LOCAL_DATE_TIME = /^\d{4}-\d{2}-\d{2}T([01]\d|2[0-3]):[0-5]\d(:[0-5]\d(\.\d+)?)?$/;

/** Problems of pta-booking, relayed with a message for the participant. */
function toClientError(failure: unknown): Problem {
  if (failure instanceof ServiceError && failure.code() === 'FreePassReserved') return refusal(failure);
  return relayed(failure, (status) => ({
    422: 'NoActiveSubscription', 409: 'SessionChanged', 404: 'SessionGone',
  } as const)[status], 'Sessions are temporarily unavailable.');
}

/** pta-booking's refusal of an appointment, with its code; anything else: the service is unavailable. */
function refusal(failure: unknown): Problem {
  if (failure instanceof ServiceError && failure.status < 500) {
    const code = failure.code();
    return problem(failure.status, (code && APPOINTMENT_REFUSALS[code]) || 'This appointment cannot be booked.', code);
  }
  return relay(failure, () => null, APPOINTMENTS_UNAVAILABLE);
}

const has = (article: Json, tag: string) => (article.profile ?? []).some((t: Json) => t.name === tag);
const names = (tags: Json[] | null | undefined) => new Set((tags ?? []).map((t) => t.name));
/** The booking's rule: an offer opens a session when its grants cover the session's profile. */
export const opens = (offer: Json, session: Json) => {
  const grants = names(offer.grants);
  return offer.grants != null && [...names(session.profile)].every((t) => grants.has(t));
};

/** The subscriptions paying for the participant's bookings to come; none when pta-booking cannot tell. */
export async function reservedBy(services: Services, req: Request, participant: string): Promise<Set<string>> {
  return new Set(await services.booking.get<string[]>(`/participants/${participant}/reserved-subscriptions`, services.of(req)).catch(() => []));
}

/** What a participant asks for an appointment: the service, its format and slot, where it takes place. */
function newAppointment(body: unknown, participant: string): Json {
  const b = (body ?? {}) as Json;
  const service = bodyUuid(b.service);
  const format = bodyText(b.format);
  const start = bodyText(b.start);
  if (start != null && !LOCAL_DATE_TIME.test(start)) throw problem(400, 'The request is not valid.');
  if (service == null || format == null || !FORMATS.has(format) || start == null) {
    throw problem(400, 'Please choose a service, where it takes place and a slot.');
  }
  return {
    article: service, format, start, participant, people: bodyNumber(b.people) ?? 1,
    address: bodyText(b.address), postcode: bodyText(b.postcode), venue: bodyUuid(b.venue),
  };
}

/**
 * Sessions offered to participants and their own bookings, relayed to pta-booking (the source of truth); personal
 * training in a free slot of the coach: the services, their free slots and the gyms (public), and the booking.
 */
export function sessionRoutes(api: Router, services: Services, participantOf: (req: Request, res: Response) => Promise<Participant>,
  configuredUrl: string | undefined): void {
  const { booking, shopping, customer, invoicing } = services;

  /** Sessions of the period; for a signed-in participant, each one tells the status of their booking. */
  api.get('/sessions', async (req, res) => {
    const participant = (await participantOf(req, res)).id();
    const query = { from: optionalDate(req.query.from), to: optionalDate(req.query.to), participant };
    const sessions = await booking.get<Json[]>('/sessions', services.of(req, { query })).catch((f) => { throw toClientError(f); });
    res.json(await translated(services, req, sessions));
  });

  /**
   * A session's overview: course objectives, instructor, venue and the conditions to take part. Public; the signed-in
   * participant also learns their booking and whether they hold a subscription giving access. When the catalogue or the
   * customer's subscriptions cannot be fetched, the rest is answered, flagged incomplete.
   */
  api.get('/sessions/:id/overview', async (req, res) => {
    const id = uuid(req.params.id);
    const linked = (await participantOf(req, res)).id();
    const details = await booking.get<Json>(`/sessions/${id}/details`, services.of(req, { query: { participant: linked } }))
      .catch((f) => { throw toClientError(f); });
    const [article, access] = await Promise.all([
      shopping.get<Json>(`/articles/${details.articleId}`, services.of(req)).catch(() => undefined),
      accessTo(req, details, linked).catch(() => undefined),
    ]);
    const deadline: string | undefined = details.cancellableUntil ?? undefined;
    const course = article?.course;
    res.json({
      session: withTitles(details.session, article ? [article] : []),
      course: course == null ? null : {
        objectives: course.objectives, level: course.level, prerequisites: course.prerequisites, whatToBring: course.whatToBring,
        translations: courseTextsOf(article),
      },
      instructor: details.instructor,
      venue: details.venue,
      note: details.note,
      cancellationHours: details.cancellationHours,
      cancellableUntil: deadline,
      cancellationOpen: deadline == null || Date.now() < new Date(deadline).getTime(),
      access: (access ?? []).map((a) => (a.offered && article ? { ...a, name: article.name?.content ?? a.name, names: namesOf(article) } : a)),
      youHoldOne: linked == null || access == null ? null : access.some((a) => a.held),
      incomplete: article === undefined || access === undefined,
    });
  });

  /**
   * Subscriptions and passes opening the session: those on sale, and those the participant holds on its day, a free pass
   * for it first.
   */
  async function accessTo(req: Request, details: Json, linked: string | undefined): Promise<Json[]> {
    const day: string = details.session?.day;
    const held = async () => {
      if (linked == null) return { articles: new Set<string>(), pass: false, free: false };
      const subscriptions = (await customer.get<Json[]>(`/customers/${linked}/subscriptions`, services.of(req)))
        .filter((s) => s.validity == null || (day >= s.validity.from && (s.validity.to == null || day <= s.validity.to)));
      const passes = subscriptions.filter((s) => s.offered && s.credits > 0 && s.articleId?.id === details.articleId);
      // reserved by the booking of this session, or by another one
      const reserved = passes.length && details.session?.participantBooking == null ? await reservedBy(services, req, linked) : new Set<string>();
      return {
        // a pass used up opens nothing: another can be bought
        articles: new Set(subscriptions.filter((s) => !s.offered && (s.quota?.max == null || s.credits > 0)).map((s) => s.articleId?.id)),
        pass: passes.length > 0,
        free: passes.some((s) => !reserved.has(s.id?.id)),
      };
    };
    const kinds = ['SUBSCRIPTION', 'PASS'];
    const [eligible, all, onSale, holds] = await Promise.all([
      shopping.get<Json[]>(`/articles/${details.articleId}/subscriptions`, services.of(req)),
      shopping.get<Json[]>('/articles', services.of(req, { query: { tag: kinds, onSale: false } })),
      shopping.get<Json[]>('/articles', services.of(req, { query: { tag: kinds, onSale: true } })),
      held(),
    ]);
    const saleIds = new Set(onSale.map((a) => a.id?.id));
    const free = holds.pass ? [{ id: details.articleId, name: details.session?.title, onSale: false, held: holds.free, offered: true, reserved: !holds.free }] : [];
    return [...free, ...all
      .filter((a) => eligible.some((e) => e.id === a.id?.id))
      .map((a) => ({
        id: a.id.id, name: a.name?.content, names: namesOf(a), onSale: saleIds.has(a.id.id), held: holds.articles.has(a.id.id), trial: has(a, 'TRIAL'),
        price: a.price?.value ?? null,
      }))
      .filter((a) => a.onSale || a.held)
      .sort((a, b) => Number(b.held) - Number(a.held) || (a.name < b.name ? -1 : a.name > b.name ? 1 : 0))];
  }

  /** Books a seat (or a place on the waiting list) for the signed-in participant. */
  api.post('/sessions/:id/booking', async (req, res) => {
    const id = uuid(req.params.id);
    const participant = (await participantOf(req, res)).requireLinkedFromSpa();
    const booked = await booking.post<Json>(`/sessions/${id}/bookings/${participant}`, services.of(req))
      .catch((f) => { throw toClientError(f); });
    res.status(201).json({ session: booked.session?.id, status: booked.status });
  });

  /** Cancels the signed-in participant's booking, or leaves the waiting list. */
  api.delete('/sessions/:id/booking', async (req, res) => {
    const id = uuid(req.params.id);
    const participant = (await participantOf(req, res)).requireLinkedFromSpa();
    try {
      await booking.delete(`/sessions/${id}/bookings/${participant}`, services.of(req));
    } catch (failure) {
      if (!(failure instanceof ServiceError && failure.status === 422)) throw toClientError(failure);
      // booking refuses a cancellation (422) only once the course's deadline has passed: tell which one
      const hours = await booking.get<Json>(`/sessions/${id}/details`, services.of(req, { query: { participant } }))
        .then((d) => d.cancellationHours ?? null, () => null);
      throw hours == null ? refused(422, 'CancellationsClosed') : refused(422, 'CancellationClosed', { hours });
    }
    res.status(204).end();
  });

  /** The services booked as appointments, on sale today, each with the trial that opens it, if any. */
  api.get('/appointments/services', async (req, res) => {
    const [list, offers] = await Promise.all([
      shopping.get<Json[]>('/articles', services.of(req, { query: { tag: ['SESSION'], onSale: true } })),
      // the trial is a nicety
      shopping.get<Json[]>('/articles', services.of(req, { query: { tag: ['SUBSCRIPTION', 'PASS'], onSale: true } })).catch(() => []),
    ]).catch((f) => { throw relay(f, () => null, APPOINTMENTS_UNAVAILABLE); });
    res.json(list.filter((a) => a.appointment != null).map((a) => {
      const trial = offers.find((o) => has(o, 'TRIAL') && opens(o, a));
      return {
        id: a.id.id, name: a.name?.content, names: namesOf(a),
        description: a.description?.content ?? null, descriptions: descriptionsOf(a),
        durationMinutes: a.appointment.durationMinutes ?? 0, formats: a.appointment.formats, maxPeople: a.appointment.maxPeople ?? 0,
        equipmentIncluded: a.appointment.equipmentIncluded ?? false,
        trial: trial ? { id: trial.id.id, name: trial.name?.content, names: namesOf(trial), price: trial.price?.value ?? null } : null,
      };
    }));
  });
  /** The free slots of the service in the format, by default the coming week. */
  api.get('/appointments/slots', async (req, res) => {
    const service = optionalUuid(req.query.service);
    const format = text(req.query.format);
    if (service == null || format == null || !FORMATS.has(format)) throw problem(400, 'Please choose a service and where it takes place.');
    const query = { article: service, format, from: optionalDate(req.query.from), to: optionalDate(req.query.to), postcode: text(req.query.postcode) };
    res.json(await booking.get('/appointments/slots', services.of(req, { query }))
      .catch((f) => { throw relay(f, () => null, APPOINTMENTS_UNAVAILABLE); }));
  });
  /** The gyms where sessions can take place. */
  api.get('/appointments/gyms', async (req, res) => {
    res.json(await booking.get('/venues', services.of(req)).catch((f) => { throw relay(f, () => null, APPOINTMENTS_UNAVAILABLE); }));
  });

  /** Where the business's sessions take place. */
  api.get('/venues', async (req, res) => {
    const venues = await booking.get<Json[]>('/venues', services.of(req)).catch((f) => { throw relay(f, () => null, 'Venues are temporarily unavailable.'); });
    res.json(venues.map(({ id, name, address, accessNotes, mapUrl, position, country }) => ({ id, name, address, accessNotes, mapUrl, position, country })));
  });

  /** Books the appointment for the signed-in participant, with a credit of their pass. */
  api.post('/me/appointments', async (req, res) => {
    const participant = (await participantOf(req, res)).requireLinkedFromSpa();
    const appointment = newAppointment(req.body, participant);
    const booked = await booking.post<Json>('/appointments', services.of(req, { body: appointment })).catch((f) => { throw refusal(f); });
    res.status(201).json((await translated(services, req, [booked]))[0]);
  });
  /**
   * Pays for the session and books it: the slot is held for the participant, then they pay on Stripe's page (in their
   * {@code language}); once paid, the session is booked (pta-invoicing confirms the hold).
   */
  api.post('/me/appointments/checkout', async (req, res) => {
    const participant = (await participantOf(req, res)).requireLinkedFromSpa();
    const appointment = newAppointment(req.body, participant);
    const base = publicUrl(req, configuredUrl);
    const held = await booking.post<Json>('/appointments/holds', services.of(req, { body: appointment })).catch((f) => { throw refusal(f); });
    let order: Json;
    try {
      order = await invoicing.post('/checkouts/appointments', services.of(req, { body: {
        customer: participant, article: appointment.article, format: appointment.format, session: held.id, day: held.day,
        successUrl: `${base}/shop/payment?order={order}`, cancelUrl: `${base}/book?payment=cancelled&held=${held.id}`, language: text(req.query.language),
      } }));
    } catch (failure) {
      await booking.delete(`/appointments/${held.id}/hold`, services.of(req, { query: { participant } })).catch(() => undefined);
      throw paymentUnavailable(failure, 'Online payment is temporarily unavailable. You can still book with a pass.');
    }
    res.status(201).json({ id: order.id, checkoutUrl: order.checkoutUrl });
  });
  /** Back from the payment page without paying: the slot held for the participant is free again; nothing to do if it is already. */
  api.delete('/me/appointments/holds/:session', async (req, res) => {
    const session = uuid(req.params.session);
    const participant = (await participantOf(req, res)).requireLinkedFromSpa();
    await booking.delete(`/appointments/${session}/hold`, services.of(req, { query: { participant } }))
      .catch((f) => { if (!isStatus(f, 404)) throw relay(f, () => null, APPOINTMENTS_UNAVAILABLE); });
    res.status(204).end();
  });
}
