import type { Request, Response, Router } from 'express';
import {
  bodyDate, bodyNumber, bodyText, bodyTime, bodyUuid, flag, optionalDate, plusDays, problem, relayDetail, ServiceError, secondsOf, today, uuid,
} from '@pta/portal-kit';
import { type FormerClients, isNobody } from './former.ts';
import { refused } from './refusals.ts';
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
export function sessionRoutes(api: Router, services: Services, former: FormerClients): void {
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
      saidByThePage(f);
      if (!(f instanceof ServiceError) || f.code() !== 'InstructorBusy') throw relayDetail(f, UNAVAILABLE);
      const { clashes } = f.body as Json;
      res.status(409).type('application/problem+json')
        .send(JSON.stringify({ ...problem(409, f.detail() ?? 'The instructor is busy.', 'InstructorBusy').body(), clashes }));
    }
  }
  /** What the page says in its language: the word is wrong, or the client is paying. */
  function saidByThePage(f: unknown): void {
    const code = f instanceof ServiceError ? f.code() : undefined;
    if (code === 'WordInvalid' || code === 'BeingPaid') throw refused(code);
  }
  const wordOf = (req: Request) => bodyText(req.body?.word)?.trim() || null;
  const refuseBusy = (req: Request) => !flag(req.query.evenIfBusy);

  /** {@code former}: they closed their account, and who they were is not for who asks. */
  interface Participant { name?: string; reachable: boolean; former?: true }
  /** Participant id → name, and whether they can be written to; empty when pta-customer cannot answer, so that the bookings stay listed. */
  async function participants(req: Request, res: Response): Promise<Map<string, Participant>> {
    const names = new Map<string, Participant>();
    try {
      const owner = await former.isOwner(req, res);
      for (const c of await services.customer.get<Json[]>('/customers', inBusiness(req))) {
        const id = c?.id?.id;
        if (id != null && !names.has(id)) {
          names.set(id, isNobody(c, owner) ? { former: true, reachable: true } : { name: `${c.firstName?.content ?? ''} ${c.lastName?.content ?? ''}`.trim(), reachable: Boolean(c.email?.address) });
        }
      }
    } catch {
      // the names then missing
    }
    return names;
  }

  /** A personal training with who its client is ({@code clientName}, or {@code clientFormer}); a class as it is. */
  function withClient(session: Json, clients: Map<string, Participant>): Json {
    if (session?.client == null) return session;
    const client = clients.get(session.client);
    return {
      ...session, clientName: client?.name,
      ...(client?.former ? { clientFormer: true } : {}), ...(client?.reachable === false ? { clientUnreachable: true } : {}),
    };
  }

  /**
   * The sessions from {@code from} (default today) to {@code to} (default a week later), in chronological order: the
   * classes, and the personal trainings with their client. Where a client lives, and their video room, are left to the
   * session's page.
   */
  api.get('/sessions', async (req, res) => {
    const start = optionalDate(req.query.from) ?? today();
    const end = optionalDate(req.query.to) ?? plusDays(start, 6);
    if (end < start) throw problem(400, 'The end of the period cannot be before its start.');
    const sessions = await booking.get<Json[]>('/sessions', inBusiness(req, { query: { from: start, to: end, appointments: true } })).catch(relay);
    const clients = sessions.some((s) => s.client != null) ? await participants(req, res) : new Map();
    const shown = sessions.map(({ meetingUrl: _, ...s }) => withClient(s.format === 'HOME' ? { ...s, location: '' } : s, clients));
    res.json(shown.sort((a, b) => compare(a.day, b.day) || secondsOf(a.start) - secondsOf(b.start)));
  });

  /** For each session without an instructor of the period: those free then, the best one first (pta-booking's policy). */
  api.get('/sessions/proposals', async (req, res) => {
    const from = optionalDate(req.query.from) ?? today();
    const to = optionalDate(req.query.to) ?? plusDays(from, 6);
    res.json(await booking.get('/sessions/proposals', inBusiness(req, { query: { from, to } })).catch(relay));
  });

  api.get('/sessions/:id', async (req, res) => {
    const id = uuid(req.params.id);
    const details = await booking.get<Json>(`/sessions/${id}/details`, inBusiness(req, { query: { appointments: true } })).catch(relay);
    const bookings = await booking.get<Json[]>(`/sessions/${id}/bookings`, inBusiness(req)).catch(relay);
    const clients = await participants(req, res);
    // of a series: this session and the later ones, to change or cancel them together
    const following = details.session?.series == null ? []
      : await booking.get<Json[]>(`/sessions/${id}/following`, inBusiness(req)).catch(relay);
    const row = (b: Json, position: number | null) => {
      const participant = b.participant?.id ?? null;
      const client = clients.get(participant);
      return {
        participantId: participant, participantName: client?.name ?? null, status: b.status, bookedAt: b.bookedAt, position,
        ...(client?.former ? { former: true } : {}),
        // only what is known: no e-mail address, they are to be called
        ...(client?.reachable === false ? { unreachable: true } : {}),
      };
    };
    // seats by name, then the waiting list in its order (first in, first out)
    const seats = bookings.filter((b) => b.status !== 'WAITING').map((b) => row(b, null))
      .sort((a, b) => ((ORDER[a.status] ?? 2) - (ORDER[b.status] ?? 2)) || compare(a.participantName ?? '', b.participantName ?? ''));
    const waiting = bookings.filter((b) => b.status === 'WAITING')
      .sort((a, b) => (a.bookedAt == null ? (b.bookedAt == null ? 0 : -1) : b.bookedAt == null ? 1 : Date.parse(a.bookedAt) - Date.parse(b.bookedAt)))
      .map((b, i) => row(b, i + 1));
    res.json({
      session: withClient(details.session, clients),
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
  /**
   * Changes the session; {@code following}: the later ones of its series too, in what changed. {@code word}: to the
   * clients, in the e-mail telling them that it moves.
   */
  api.put('/sessions/:id', async (req, res) => {
    const id = uuid(req.params.id);
    const input = checked(req.body);
    await save(res, 200, booking.put(`/sessions/${id}`,
      inBusiness(req, { body: { ...input, word: wordOf(req) }, query: { following: flag(req.query.following), refuseBusy: refuseBusy(req) } })));
  });
  /**
   * Gives the session its instructor (null: none); {@code following}: the later ones like it too. The sessions changed.
   * {@code word}: to the client of a personal training, in the e-mail telling them who leads it.
   */
  api.put('/sessions/:id/instructor', async (req, res) => {
    const id = uuid(req.params.id);
    const instructorId = bodyUuid(req.body?.instructorId) ?? null;
    const word = wordOf(req);
    await save(res, 200, booking.put(`/sessions/${id}/instructor`,
      inBusiness(req, { body: word ? { instructorId, word } : { instructorId }, query: { following: flag(req.query.following), refuseBusy: refuseBusy(req) } })));
  });
  /**
   * Cancels the session: it is removed with its bookings, and the clients are told by e-mail, with {@code word} if any;
   * {@code following}: the later ones of its series too.
   */
  api.post('/sessions/:id/cancellation', async (req, res) => {
    const id = uuid(req.params.id);
    await booking.post(`/sessions/${id}/cancellation`, inBusiness(req, { body: { word: wordOf(req) }, query: { following: flag(req.query.following) } }))
      .catch((f) => { saidByThePage(f); return relay(f); });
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
