import type { Request, Response, Router } from 'express';
import {
  bodyNumber, bodyText, bodyTexts, bodyUuid, claim, displayName, isStatus, optionalDate, plusDays, problem, relayDetail, type Service, type SignIn, text,
  today, uuid,
} from '@pta/portal-kit';
import type { Coach, CoachBusiness } from './coach.ts';

type Json = Record<string, any>;
const UNAVAILABLE = 'Your agenda is temporarily unavailable.';
const NOT_YOURS = 'Not one of your sessions.';
/** The longest calendar: a month's six weeks, as its grid shows them. */
export const CALENDAR_DAYS = 42;
/** names in alphabetical order, accents aside; an unknown participant last */
const ROLL_CALL = new Intl.Collator('fr');
/** None defined yet: no opening hours, starts every 30 minutes. */
export const NONE = { week: [], daysOff: [], bufferMinutes: 0, noticeMinutes: 0, stepMinutes: 30, homeAreas: [] };

/** "First Last" (the parts pta-customer has). */
export function customerName(c: Json): string {
  return [c.firstName, c.lastName].filter((p) => p != null).map((p) => p.content).join(' ');
}

/** Who closed their account is nobody any more to a coach: {@code former} in place of their name. */
export const isFormer = (c: Json) => c.closing != null;

/** The Monday of the week of {@code date}. */
export function mondayOf(date: string): string {
  const [y, m, d] = date.split('-').map(Number);
  return plusDays(date, -((new Date(y, m - 1, d).getDay() + 6) % 7));
}

/** Whether the session has started (server time). */
function started(day: string, start: string): boolean {
  return Date.now() >= new Date(`${day}T${start}`).getTime();
}

/** The availability as pta-booking takes it: its known fields only. */
function availability(body: unknown): Json {
  if (body == null || typeof body !== 'object') throw problem(400, 'The availability is required.');
  const b = body as Json;
  const list = (value: unknown) => {
    if (value == null) return null;
    if (!Array.isArray(value)) throw problem(400, 'The request is not valid.');
    return value as Json[];
  };
  return {
    week: list(b.week)?.map((h) => ({ day: bodyText(h?.day), from: bodyText(h?.from), to: bodyText(h?.to), formats: bodyTexts(h?.formats) })),
    daysOff: list(b.daysOff)?.map((d) => ({ from: bodyText(d?.from), to: bodyText(d?.to), note: bodyText(d?.note) })),
    bufferMinutes: bodyNumber(b.bufferMinutes) ?? 0,
    noticeMinutes: bodyNumber(b.noticeMinutes) ?? 0,
    stepMinutes: bodyNumber(b.stepMinutes) ?? 0,
    homeAreas: bodyTexts(b.homeAreas),
  };
}

/**
 * The coach's day across the businesses they coach for: the sessions they lead (classes and appointments) in their
 * order, each with its business and who comes, and how to reach them; their availability for appointments. Only the
 * coach's own sessions and their participants.
 */
export function agendaRoutes(api: Router, coachOf: (req: Request, res: Response) => Coach, booking: Service, customers: Service, signIn: SignIn): void {
  const relay = (f: unknown) => { throw relayDetail(f, UNAVAILABLE); };

  /** Who booked, as pta-customer knows them; a participant it cannot tell about keeps its booking. */
  async function participant(business: string, b: Json): Promise<Json> {
    const id = b.participant?.id;
    try {
      const c = await customers.get<Json>(`/customers/${id}`, { tenant: business });
      if (isFormer(c)) return { id, name: null, former: true, status: b.status, attendance: b.attendance ?? null, email: null, phone: null, notes: null };
      return { id, name: customerName(c), status: b.status, attendance: b.attendance ?? null,
        email: c.email?.address ?? null, phone: c.phone?.number ?? null, notes: c.notes ?? null };
    } catch {
      return { id, name: null, status: b.status, attendance: b.attendance ?? null, email: null, phone: null, notes: null };
    }
  }

  /** The business's venues by id; none when they cannot be read: the sessions still tell their place. */
  async function venuesOf(business: string): Promise<Map<string, Json>> {
    const venues = await booking.get<Json[]>('/venues', { tenant: business }).catch(() => []);
    return new Map(venues.map((v) => [v.id, {
      name: v.name, address: v.address ?? null, accessNotes: v.accessNotes ?? null, mapUrl: v.mapUrl ?? null, position: v.position ?? null,
      country: v.country ?? null }]));
  }

  async function withParticipants(business: CoachBusiness, s: Json, venues: Map<string, Json>): Promise<Json> {
    const bookings = await booking.get<Json[]>(`/sessions/${s.id}/bookings`, { tenant: business.id }).catch(relay);
    const participants: Json[] = [];
    for (const b of bookings) participants.push(await participant(business.id, b));
    // who had a seat by name (a roll call), then the waiting list in its order
    const callName = (p: Json) => (p.status === 'WAITING' ? '' : p.name);
    participants.sort((x, y) => {
      const waiting = Number(x.status === 'WAITING') - Number(y.status === 'WAITING');
      if (waiting) return waiting;
      const a = callName(x);
      const b = callName(y);
      return a == null ? (b == null ? 0 : 1) : b == null ? -1 : ROLL_CALL.compare(a, b);
    });
    return {
      id: s.id, business, title: s.title, start: s.start, stop: s.stop, location: s.location, minSeats: s.minSeats,
      maxSeats: s.maxSeats, bookedSeats: s.bookedSeats ?? 0, waitlisted: s.waitlisted ?? 0, confirmed: s.confirmed ?? false,
      format: s.format, people: s.people, meetingUrl: s.meetingUrl, started: started(s.day, s.start), participants,
      venue: venues.get(s.venue) ?? null,
    };
  }

  /**
   * The business of one of the coach's sessions: {@code business} (default: the request's), one the coach coaches for.
   * Another coach's session is unknown here (404).
   */
  async function ownBusiness(req: Request, res: Response, session: string): Promise<string> {
    const coach = coachOf(req, res);
    const asked = text(req.query.business);
    const of = asked == null || !asked.trim() ? coach.here() : asked;
    if (!(await coach.coaches(of))) throw problem(404, NOT_YOURS);
    const instructor = await coach.instructorIn(of);
    if (!instructor) throw problem(404, NOT_YOURS);
    const details = await booking.get<Json>(`/sessions/${session}/details`, { tenant: of, query: { appointments: true } }).catch(relay);
    if (details.instructor == null || details.instructor.id !== instructor.id) throw problem(404, NOT_YOURS);
    return of;
  }

  /** The coach's day ({@code day}, default today), across their businesses. */
  api.get('/agenda', async (req, res) => {
    const coach = coachOf(req, res);
    const day = optionalDate(req.query.day) ?? today();
    const parts: { business: Json; sessions: Json[] }[] = [];
    for (const id of await coach.businesses()) {
      const business = await coach.business(id);
      const instructor = await coach.instructorIn(id);
      if (!instructor) {
        parts.push({ business: { id, name: business.name, instructor: null }, sessions: [] });
        continue;
      }
      const sessions = await booking.get<Json[]>('/sessions', {
        tenant: id, query: { from: day, to: day, instructor: instructor.id, appointments: true } }).catch(relay);
      const venues = sessions.some((s) => s.venue) ? await venuesOf(id) : new Map<string, Json>();
      const list: Json[] = [];
      for (const s of sessions) list.push(await withParticipants(business, s, venues));
      parts.push({ business: { id, name: business.name, instructor: { id: instructor.id, name: instructor.name } }, sessions: list });
    }
    const businesses = parts.map((p) => p.business).filter((b) => b.instructor != null);
    const here = businesses.find((b) => b.id === coach.here())?.instructor ?? null;
    const sessions = parts.flatMap((p) => p.sessions).sort((a, b) => (a.start < b.start ? -1 : a.start > b.start ? 1 : 0));
    res.json({ day, instructor: here, businesses, sessions });
  });

  /**
   * The coach's sessions from {@code from} to {@code to} (both included, at most {@link CALENDAR_DAYS} days; default:
   * this week), across their businesses, for the week and month views: each session without its participants, in
   * order of day and start.
   */
  api.get('/agenda/calendar', async (req, res) => {
    const coach = coachOf(req, res);
    const from = optionalDate(req.query.from) ?? mondayOf(today());
    const to = optionalDate(req.query.to) ?? plusDays(from, 6);
    if (to < from) throw problem(400, 'The calendar ends before it starts.');
    if (to > plusDays(from, CALENDAR_DAYS - 1)) throw problem(400, `The calendar spans at most ${CALENDAR_DAYS} days.`);
    const businesses: Json[] = [];
    const sessions: Json[] = [];
    for (const id of await coach.businesses()) {
      const instructor = await coach.instructorIn(id);
      if (!instructor) continue;
      const business = await coach.business(id);
      businesses.push({ id, name: business.name, instructor: { id: instructor.id, name: instructor.name } });
      const found = await booking.get<Json[]>('/sessions', {
        tenant: id, query: { from, to, instructor: instructor.id, appointments: true } }).catch(relay);
      for (const s of found) {
        sessions.push({
          id: s.id, business: { id, name: business.name }, day: s.day, title: s.title, start: s.start, stop: s.stop,
          location: s.location, minSeats: s.minSeats, maxSeats: s.maxSeats, bookedSeats: s.bookedSeats ?? 0,
          waitlisted: s.waitlisted ?? 0, confirmed: s.confirmed ?? false, format: s.format, people: s.people,
        });
      }
    }
    const at = (s: Json) => `${s.day}T${s.start}`;
    sessions.sort((a, b) => (at(a) < at(b) ? -1 : at(a) > at(b) ? 1 : 0));
    res.json({ from, to, businesses, sessions });
  });

  /**
   * Tells whether a participant came to one of the coach's sessions, once it has started (422 before, or for the
   * waiting list); null clears it. The session is of {@code business} (default: the request's), one the coach
   * coaches for. Another coach's session is unknown here (404).
   */
  api.put('/agenda/sessions/:session/participants/:participant/attendance', async (req, res) => {
    const session = uuid(req.params.session);
    const participantId = uuid(req.params.participant);
    const attendance = bodyText(req.body?.attendance) ?? null;
    const of = await ownBusiness(req, res, session);
    const told = await booking.put<Json>(`/sessions/${session}/bookings/${participantId}/attendance`,
      { tenant: of, body: { attendance } }).catch(relay);
    res.json({ attendance: told.attendance ?? null });
  });

  /** What one of the coach's sessions needs of the business's equipment, and the kinds there are, to report one. */
  api.get('/agenda/sessions/:session/equipment', async (req, res) => {
    const session = uuid(req.params.session);
    const tenant = await ownBusiness(req, res, session);
    const [needed, all] = await Promise.all([
      booking.get<Json[]>(`/equipment-needs/sessions/${session}`, { tenant }), booking.get<Json[]>('/equipment', { tenant }),
    ]).catch(relay) as [Json[], Json[]];
    res.json({
      needed: needed.map((n) => ({ id: n.equipment, name: n.name, quantity: n.quantity })),
      kinds: all.filter((e) => !e.archived).map((e) => ({ id: e.id, name: e.name })),
    });
  });

  /** Tells the staff that some equipment was damaged or missing in one of the coach's sessions. */
  api.post('/agenda/sessions/:session/equipment-reports', async (req, res) => {
    const session = uuid(req.params.session);
    const { equipment, problem: wrong, quantity, note } = (req.body ?? {}) as Json;
    if (!['DAMAGED', 'MISSING'].includes(wrong) || !Number.isInteger(quantity) || quantity < 1) {
      throw problem(400, 'Please say what is wrong, and with how many.');
    }
    const kind = bodyUuid(equipment);
    if (!kind) throw problem(400, 'Please choose the equipment.');
    const tenant = await ownBusiness(req, res, session);
    const me = (await signIn.user(req, res))!;
    const by = { role: 'COACH', id: me.sub, name: claim(me, 'given_name') ?? displayName(me) };
    const body = { equipment: kind, session, problem: wrong, quantity, note: bodyText(note)?.trim() || null, by };
    const report = await booking.post<Json>('/equipment-reports', { tenant, body }).catch(relay);
    res.status(201).json({ id: report.id });
  });

  /** When the coach takes appointments in the request's business. */
  api.get('/availability', async (req, res) => {
    const id = await instructorHere(coachOf(req, res));
    try {
      res.json(await booking.get(`/instructors/${id}/availability`, { tenant: coachOf(req, res).here() }));
    } catch (failure) {
      if (isStatus(failure, 404)) res.json(NONE);
      else throw relayDetail(failure, 'Your availability is temporarily unavailable.');
    }
  });
  /** Replaces the coach's availability; 422 with the reason when it is not valid. */
  api.put('/availability', async (req, res) => {
    const written = availability(req.body);
    const coach = coachOf(req, res);
    const id = await instructorHere(coach);
    res.json(await booking.put(`/instructors/${id}/availability`, { tenant: coach.here(), body: written })
      .catch((f) => { throw relayDetail(f, 'Your availability is temporarily unavailable.'); }));
  });
}

async function instructorHere(coach: Coach): Promise<string> {
  const found = await coach.instructor();
  if (!found) throw problem(404, 'You do not coach for this business.');
  return found.id;
}
