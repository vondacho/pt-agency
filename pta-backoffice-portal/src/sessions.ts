import type { Request, Response, Router } from 'express';
import {
  bodyDate, bodyNumber, bodyText, bodyTime, bodyUuid, flag, optionalDate, plusDays, problem, relayDetail, ServiceError, secondsOf, today, uuid,
} from '@pta/portal-kit';
import { compare, inBusiness, type Json, type Services } from './services.ts';

const UNAVAILABLE = 'The sessions are temporarily unavailable.';
/** As many as pta-booking takes. */
const MAX_SERIES = 104;

/** A session to schedule, or the new values of one ({@code articleId} only read on creation). */
function checked(body: unknown): Json {
  const b = (body ?? {}) as Json;
  if (typeof b !== 'object') throw problem(400, 'The request is not valid.');
  const input = {
    articleId: bodyUuid(b.articleId), title: bodyText(b.title), day: bodyDate(b.day), start: bodyTime(b.start),
    stop: bodyTime(b.stop), location: bodyText(b.location), minSeats: bodyNumber(b.minSeats), maxSeats: bodyNumber(b.maxSeats),
    instructorId: bodyUuid(b.instructorId), venueId: bodyUuid(b.venueId), note: bodyText(b.note),
  };
  if (!input.title?.trim() || input.day == null || input.start == null || input.stop == null
    || !(input.location?.trim() || input.venueId)) {
    throw problem(400, 'Title, day, start, end and a venue or location are required.');
  }
  if (secondsOf(input.stop) <= secondsOf(input.start)) throw problem(400, 'The session must end after it starts.');
  if (input.minSeats != null && input.maxSeats != null && input.minSeats > input.maxSeats) {
    throw problem(400, 'The minimum of participants cannot exceed the maximum.');
  }
  return {
    ...input,
    title: input.title.trim(),
    // left out: the venue's name
    location: input.location?.trim() || null,
    note: input.note == null || !input.note.trim() ? null : input.note.trim(),
  };
}

/** The days of a series: 1 to {@link MAX_SERIES}, in order, each once. */
function seriesDays(value: unknown): string[] {
  if (!Array.isArray(value) || value.length === 0) throw problem(400, 'Choose at least one day.');
  const days = [...new Set(value.map((d) => bodyDate(d) ?? ''))].sort();
  if (days[0] === '') throw problem(400, 'The request is not valid.');
  if (days.length > MAX_SERIES) throw problem(400, `A series has at most ${MAX_SERIES} sessions.`);
  return days;
}

/** Article id → 1 to 5, for each class rated. */
function scoresOf(value: unknown): Record<string, number> {
  if (value == null || typeof value !== 'object' || Array.isArray(value)) throw problem(400, 'The request is not valid.');
  return Object.fromEntries(Object.entries(value).map(([article, score]) => {
    if (!Number.isInteger(score) || score < 1 || score > 5) throw problem(400, 'A rating goes from 1 to 5.');
    return [bodyUuid(article)!, score];
  }));
}

const ORDER: Record<string, number> = { DONE: 0, PREBOOKED: 1 };

/** The sessions: a period's planning, and each session with its values and bookings; schedule, change, cancel. */
export function sessionRoutes(api: Router, services: Services): void {
  const booking = services.booking;
  const relay = (f: unknown) => { throw relayDetail(f, UNAVAILABLE); };

  /**
   * Answers what the write gives. An instructor already busy then: 409, code {@code InstructorBusy} and their sessions
   * ({@code clashes}), nothing being saved; the same call with {@code evenIfBusy=true} saves all the same.
   */
  async function save(res: Response, status: number, write: Promise<unknown>): Promise<void> {
    try {
      res.status(status).json(await write);
    } catch (f) {
      if (!(f instanceof ServiceError) || f.code() !== 'InstructorBusy') throw relayDetail(f, UNAVAILABLE);
      const { clashes } = f.body as Json;
      res.status(409).type('application/problem+json')
        .send(JSON.stringify({ ...problem(409, f.detail() ?? 'The instructor is busy.', 'InstructorBusy').body(), clashes }));
    }
  }
  const refuseBusy = (req: Request) => !flag(req.query.evenIfBusy);

  /** Participant id → name; empty when pta-customer cannot answer, so that the bookings stay listed. */
  async function participantNames(req: Request): Promise<Map<string, string>> {
    const names = new Map<string, string>();
    try {
      for (const c of await services.customer.get<Json[]>('/customers', inBusiness(req))) {
        const id = c?.id?.id;
        if (id != null && !names.has(id)) names.set(id, `${c.firstName?.content ?? ''} ${c.lastName?.content ?? ''}`.trim());
      }
    } catch {
      // the names then missing
    }
    return names;
  }

  /** The sessions from {@code from} (default today) to {@code to} (default a week later), in chronological order. */
  api.get('/sessions', async (req, res) => {
    const start = optionalDate(req.query.from) ?? today();
    const end = optionalDate(req.query.to) ?? plusDays(start, 6);
    if (end < start) throw problem(400, 'The end of the period cannot be before its start.');
    const sessions = await booking.get<Json[]>('/sessions', inBusiness(req, { query: { from: start, to: end } })).catch(relay);
    res.json(sessions.sort((a, b) => compare(a.day, b.day) || secondsOf(a.start) - secondsOf(b.start)));
  });

  /** For each session without an instructor of the period: those free then, the best one first (pta-booking's policy). */
  api.get('/sessions/proposals', async (req, res) => {
    const from = optionalDate(req.query.from) ?? today();
    const to = optionalDate(req.query.to) ?? plusDays(from, 6);
    res.json(await booking.get('/sessions/proposals', inBusiness(req, { query: { from, to } })).catch(relay));
  });

  api.get('/sessions/:id', async (req, res) => {
    const id = uuid(req.params.id);
    const details = await booking.get<Json>(`/sessions/${id}/details`, inBusiness(req)).catch(relay);
    const bookings = await booking.get<Json[]>(`/sessions/${id}/bookings`, inBusiness(req)).catch(relay);
    const names = await participantNames(req);
    // of a series: this session and the later ones, to change or cancel them together
    const following = details.session?.series == null ? []
      : await booking.get<Json[]>(`/sessions/${id}/following`, inBusiness(req)).catch(relay);
    const row = (b: Json, position: number | null) => {
      const participant = b.participant?.id ?? null;
      return { participantId: participant, participantName: names.get(participant) ?? null, status: b.status, bookedAt: b.bookedAt, position };
    };
    // seats by name, then the waiting list in its order (first in, first out)
    const seats = bookings.filter((b) => b.status !== 'WAITING').map((b) => row(b, null))
      .sort((a, b) => ((ORDER[a.status] ?? 2) - (ORDER[b.status] ?? 2)) || compare(a.participantName ?? '', b.participantName ?? ''));
    const waiting = bookings.filter((b) => b.status === 'WAITING')
      .sort((a, b) => (a.bookedAt == null ? (b.bookedAt == null ? 0 : -1) : b.bookedAt == null ? 1 : Date.parse(a.bookedAt) - Date.parse(b.bookedAt)))
      .map((b, i) => row(b, i + 1));
    res.json({
      session: details.session,
      articleId: details.articleId ?? null,
      instructorId: details.instructor?.id ?? null,
      venueId: details.venue?.id ?? null,
      venueName: details.venue?.name ?? null,
      note: details.note ?? null,
      bookings: [...seats, ...waiting],
      following: following.filter((s) => s.id !== id).map((s) => ({ id: s.id, day: s.day, booked: (s.bookedSeats ?? 0) + (s.waitlisted ?? 0) })),
    });
  });

  api.post('/sessions', async (req, res) => {
    if (req.body?.articleId == null) throw problem(400, "Choose the session's article.");
    const input = checked(req.body);
    await save(res, 201, booking.post('/sessions', inBusiness(req, { body: input, query: { refuseBusy: refuseBusy(req) } })));
  });
  /** Schedules the session on each of {@code days}, as a series; the sessions made. */
  api.post('/sessions/series', async (req, res) => {
    if (req.body?.articleId == null) throw problem(400, "Choose the session's article.");
    const days = seriesDays(req.body.days);
    const session = checked({ ...req.body, day: days[0] });
    await save(res, 201, booking.post('/sessions/series',
      inBusiness(req, { body: { session, days }, query: { refuseBusy: refuseBusy(req) } })));
  });
  /** Changes the session; {@code following}: the later ones of its series too, in what changed. */
  api.put('/sessions/:id', async (req, res) => {
    const id = uuid(req.params.id);
    const input = checked(req.body);
    await save(res, 200, booking.put(`/sessions/${id}`,
      inBusiness(req, { body: input, query: { following: flag(req.query.following), refuseBusy: refuseBusy(req) } })));
  });
  /** Gives the session its instructor (null: none); {@code following}: the later ones like it too. The sessions changed. */
  api.put('/sessions/:id/instructor', async (req, res) => {
    const id = uuid(req.params.id);
    const instructorId = bodyUuid(req.body?.instructorId) ?? null;
    await save(res, 200, booking.put(`/sessions/${id}/instructor`,
      inBusiness(req, { body: { instructorId }, query: { following: flag(req.query.following), refuseBusy: refuseBusy(req) } })));
  });
  /** Cancels the session: it is removed with its bookings; {@code following}: the later ones of its series too. */
  api.delete('/sessions/:id', async (req, res) => {
    const id = uuid(req.params.id);
    await booking.delete(`/sessions/${id}`, inBusiness(req, { query: { following: flag(req.query.following) } })).catch(relay);
    res.status(204).end();
  });
  api.get('/instructors', async (req, res) => {
    res.json(await booking.get('/instructors', inBusiness(req)).catch(relay));
  });
  /** How well staff find each instructor leads each class: for the back office only. */
  api.get('/ratings', async (req, res) => {
    res.json(await booking.get('/ratings', inBusiness(req)).catch(relay));
  });
  api.put('/instructors/:id/ratings', async (req, res) => {
    const id = uuid(req.params.id);
    const scores = scoresOf(req.body?.scores);
    res.json(await booking.put(`/instructors/${id}/ratings`, inBusiness(req, { body: { scores } })).catch(relay));
  });
}
