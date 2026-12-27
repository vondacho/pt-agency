import { randomUUID } from 'node:crypto';
import type { Request, Response, Router } from 'express';
import {
  bodyDate, bodyText, bodyUuid, claim, displayName, optionalDate, problem, relayDetail, rolesHere, ServiceError, type SignIn, uuid,
} from '@pta/portal-kit';
import { inBusiness, type Json, type Services } from './services.ts';

const UNAVAILABLE = 'The equipment is temporarily unavailable.';
const relay = (f: unknown): never => { throw relayDetail(f, UNAVAILABLE); };

const KINDS = ['ADDED', 'REMOVED', 'MOVED', 'HEALTH', 'COUNTED', 'USED'];
const HEALTHS = ['GOOD', 'WORN', 'TO_REPAIR'];
const REASONS = ['BROKEN', 'LOST', 'SOLD', 'GIVEN'];

function oneOf(value: unknown, known: string[]): string | null {
  if (value == null || value === '') return null;
  if (typeof value !== 'string' || !known.includes(value)) throw problem(400, 'The request is not valid.');
  return value;
}

function described(body: unknown): Json {
  const b = (body ?? {}) as Json;
  const name = bodyText(b.name)?.trim();
  if (!name) throw problem(400, "The equipment's name is required.");
  return { name, note: bodyText(b.note)?.trim() || null, archived: b.archived === true };
}

/** The equipment the business owns (pta-booking): the staff count it, and see what happened to it. */
export function equipmentRoutes(api: Router, services: Services, signIn: SignIn): void {
  const booking = services.booking;

  /** Who changes it is who is signed in. */
  async function by(req: Request, res: Response): Promise<Json> {
    const user = (await signIn.user(req, res))!;
    const roles = await rolesHere(signIn, req, res);
    return { role: roles.has('owner') ? 'OWNER' : 'STAFF', id: user.sub, name: claim(user, 'given_name') ?? displayName(user) };
  }

  api.get('/equipment', async (req, res) => {
    res.json(await booking.get('/equipment', inBusiness(req)).catch(relay));
  });

  api.post('/equipment', async (req, res) => {
    const body = described(req.body);
    res.status(201).json(await booking.put(`/equipment/${randomUUID()}`, inBusiness(req, { body })).catch(relay));
  });

  /** One, with its history (the latest lines first). */
  api.get('/equipment/:id', async (req, res) => {
    const id = uuid(req.params.id);
    const [equipment, entries] = await Promise.all([
      booking.get<Json>(`/equipment/${id}`, inBusiness(req)),
      booking.get<Json[]>(`/equipment/${id}/entries`, inBusiness(req)),
    ]).catch(relay) as [Json, Json[]];
    // who did it by name: accounts stay here
    res.json({ ...equipment, entries: entries.map((e) => ({ ...e, by: e.by?.name ?? null })) });
  });

  api.put('/equipment/:id', async (req, res) => {
    const id = uuid(req.params.id);
    const body = described(req.body);
    // pta-booking registers an unknown id: only change one that exists
    await booking.get(`/equipment/${id}`, inBusiness(req)).catch(relay);
    res.json(await booking.put(`/equipment/${id}`, inBusiness(req, { body })).catch(relay));
  });

  api.delete('/equipment/:id', async (req, res) => {
    await booking.delete(`/equipment/${uuid(req.params.id)}`, inBusiness(req)).catch(relay);
    res.status(204).end();
  });

  /** Changes the counts, or notes a use. */
  api.post('/equipment/:id/entries', async (req, res) => {
    const id = uuid(req.params.id);
    const body = { ...change(req.body), by: await by(req, res) };
    res.status(201).json(await booking.post(`/equipment/${id}/entries`, inBusiness(req, { body })).catch(relayCount));
  });

  /** How often and where it was used, by default over 30 days. */
  api.get('/equipment/:id/usage', async (req, res) => {
    const query = { from: optionalDate(req.query.from), to: optionalDate(req.query.to) };
    res.json(await booking.get(`/equipment/${uuid(req.params.id)}/usage`, inBusiness(req, { query })).catch(relay));
  });

  /** What each session of the classes needs. */
  api.get('/equipment-needs', async (req, res) => {
    res.json(await booking.get('/equipment-needs', inBusiness(req)).catch(relay));
  });

  api.put('/equipment-needs/:article', async (req, res) => {
    const article = uuid(req.params.article);
    if (!Array.isArray(req.body?.needs)) throw problem(400, 'The request is not valid.');
    const needs = (req.body.needs as Json[]).map((n) => {
      const per = oneOf(n?.per, ['PARTICIPANT', 'SESSION']);
      if (!per || !Number.isInteger(n.quantity) || n.quantity < 1) throw problem(400, 'Please say how many, and for whom.');
      return { equipment: bodyUuid(n.equipment), quantity: n.quantity, per };
    });
    res.json(await booking.put(`/equipment-needs/${article}`, inBusiness(req, { body: { needs } })).catch(relay));
  });

  /** What the sessions to come will lack if they are full: by default over the coming two weeks. */
  api.get('/equipment-shortages', async (req, res) => {
    const query = { from: optionalDate(req.query.from), to: optionalDate(req.query.to) };
    res.json(await booking.get('/equipment-shortages', inBusiness(req, { query })).catch(relay));
  });

  /** What coaches found damaged or missing, not settled yet. */
  api.get('/equipment-reports', async (req, res) => {
    const reports = await booking.get<Json[]>('/equipment-reports', inBusiness(req)).catch(relay);
    res.json(reports.map((r) => ({ ...r, by: r.by?.name ?? null })));
  });

  /** Settles one with a change of the counts, or without: nothing was wrong. */
  api.post('/equipment-reports/:id/settlement', async (req, res) => {
    const id = uuid(req.params.id);
    const body = { change: req.body?.change == null ? null : change(req.body.change), by: await by(req, res) };
    const settled = await booking.post<Json>(`/equipment-reports/${id}/settlement`, inBusiness(req, { body })).catch(relayCount);
    res.json({ id, outcome: settled.outcome });
  });
}

/** A change of the counts, as pta-booking takes it: its known fields only. */
function change(input: unknown): Json {
  const b = (input ?? {}) as Json;
  const kind = oneOf(b.kind, KINDS);
  if (!kind || !Number.isInteger(b.quantity) || b.quantity < 0) throw problem(400, 'Please say what happened, and to how many.');
  return {
    kind, venue: bodyUuid(b.venue), health: oneOf(b.health, HEALTHS), quantity: b.quantity, toVenue: bodyUuid(b.toVenue),
    toHealth: oneOf(b.toHealth, HEALTHS), reason: oneOf(b.reason, REASONS), day: bodyDate(b.day), note: bodyText(b.note)?.trim() || null,
  };
}

/** Too few there: by its code, as the page says it in the user's language. */
function relayCount(f: unknown): never {
  if (f instanceof ServiceError && f.code() === 'NotEnoughEquipment') throw problem(409, f.detail() ?? 'There are not so many.', f.code());
  return relay(f);
}
