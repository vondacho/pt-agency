import type { Request, Router } from 'express';
import {
  bodyDate, bodyNumber, bodyText, bodyTime, bodyUuid, optionalDate, plusDays, problem, relayDetail, secondsOf, today, uuid,
} from '@pta/portal-kit';
import { compare, inBusiness, type Json, type Services } from './services.ts';

const UNAVAILABLE = 'The sessions are temporarily unavailable.';

/** A session to schedule, or the new values of one ({@code articleId} only read on creation). */
function checked(body: unknown): Json {
  const b = (body ?? {}) as Json;
  if (typeof b !== 'object') throw problem(400, 'The request is not valid.');
  const input = {
    articleId: bodyUuid(b.articleId), title: bodyText(b.title), day: bodyDate(b.day), start: bodyTime(b.start),
    stop: bodyTime(b.stop), location: bodyText(b.location), minSeats: bodyNumber(b.minSeats), maxSeats: bodyNumber(b.maxSeats),
    instructorId: bodyUuid(b.instructorId), venueId: bodyUuid(b.venueId), note: bodyText(b.note),
  };
  if (!input.title?.trim() || input.day == null || input.start == null || input.stop == null || !input.location?.trim()) {
    throw problem(400, 'Title, day, start, end and location are required.');
  }
  if (secondsOf(input.stop) <= secondsOf(input.start)) throw problem(400, 'The session must end after it starts.');
  if (input.minSeats != null && input.maxSeats != null && input.minSeats > input.maxSeats) {
    throw problem(400, 'The minimum of participants cannot exceed the maximum.');
  }
  return {
    ...input,
    title: input.title.trim(),
    location: input.location.trim(),
    note: input.note == null || !input.note.trim() ? null : input.note.trim(),
  };
}

const ORDER: Record<string, number> = { DONE: 0, PREBOOKED: 1 };

/** The sessions: a period's planning, and each session with its values and bookings; schedule, change, cancel. */
export function sessionRoutes(api: Router, services: Services): void {
  const booking = services.booking;
  const relay = (f: unknown) => { throw relayDetail(f, UNAVAILABLE); };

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

  api.get('/sessions/:id', async (req, res) => {
    const id = uuid(req.params.id);
    const details = await booking.get<Json>(`/sessions/${id}/details`, inBusiness(req)).catch(relay);
    const bookings = await booking.get<Json[]>(`/sessions/${id}/bookings`, inBusiness(req)).catch(relay);
    const names = await participantNames(req);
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
      note: details.note ?? null,
      bookings: [...seats, ...waiting],
    });
  });

  api.post('/sessions', async (req, res) => {
    if (req.body?.articleId == null) throw problem(400, "Choose the session's article.");
    const input = checked(req.body);
    res.status(201).json(await booking.post('/sessions', inBusiness(req, { body: input })).catch(relay));
  });
  api.put('/sessions/:id', async (req, res) => {
    const id = uuid(req.params.id);
    const input = checked(req.body);
    res.json(await booking.put(`/sessions/${id}`, inBusiness(req, { body: input })).catch(relay));
  });
  /** Cancels the session: it is removed with its bookings. */
  api.delete('/sessions/:id', async (req, res) => {
    const id = uuid(req.params.id);
    await booking.delete(`/sessions/${id}`, inBusiness(req)).catch(relay);
    res.status(204).end();
  });
  api.get('/instructors', async (req, res) => {
    res.json(await booking.get('/instructors', inBusiness(req)).catch(relay));
  });
  api.get('/venues', async (req, res) => {
    res.json(await booking.get('/venues', inBusiness(req)).catch(relay));
  });
}
