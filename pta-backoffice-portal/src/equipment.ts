import { randomUUID } from 'node:crypto';
import type { Request, RequestHandler, Response, Router } from 'express';
import {
  bodyDate, bodyNumber, bodyText, bodyUuid, claim, displayName, optionalDate, plusDays, problem, relayDetail, rolesHere, ServiceError, type SignIn, text, today, uuid,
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
  return { name, note: bodyText(b.note)?.trim() || null, archived: b.archived === true,
    // left out: as it is
    ...(typeof b.labelled === 'boolean' && { labelled: b.labelled }),
    ...(b.lifeYears != null && { lifeYears: whole(b.lifeYears) }),
    ...(b.maintenanceMonths != null && { maintenanceMonths: whole(b.maintenanceMonths) }),
  };
}

/** A whole number; zero: none. */
function whole(value: unknown): number {
  if (!Number.isInteger(value) || (value as number) < 0) throw problem(400, 'Please enter a whole number.');
  return value as number;
}

/** What only the owner sees: what it cost, and what its value comes from. */
function withoutMoney(equipment: Json): Json {
  const { lifeYears, purchases, unknown, ...rest } = equipment;
  return rest;
}

/** Due within these days: time to plan it. */
const SOON = 30;

/** The equipment the business owns (pta-booking): the staff count it, and see what happened to it; its owner alone what it costs. */
export function equipmentRoutes(api: Router, services: Services, signIn: SignIn, ownerOnly: RequestHandler): void {
  const booking = services.booking;

  /** Who changes it is who is signed in. */
  async function by(req: Request, res: Response): Promise<Json> {
    const user = (await signIn.user(req, res))!;
    const roles = await rolesHere(signIn, req, res);
    return { role: roles.has('owner') ? 'OWNER' : 'STAFF', id: user.sub, name: claim(user, 'given_name') ?? displayName(user) };
  }

  const isOwner = async (req: Request, res: Response) => (await rolesHere(signIn, req, res)).has('owner');

  /** One as who is signed in may see it. */
  async function seen(req: Request, res: Response, equipment: Json): Promise<Json> {
    return (await isOwner(req, res)) ? equipment : withoutMoney(equipment);
  }

  /** Money is the owner's to tell. */
  async function noMoney(req: Request, res: Response): Promise<void> {
    const b = (req.body ?? {}) as Json;
    if ([b.price, b.cost, b.lifeYears].some((v) => v != null) && !(await isOwner(req, res))) {
      throw problem(403, "What equipment costs is the owner's to tell.");
    }
  }

  api.get('/equipment', async (req, res) => {
    const all = await booking.get<Json[]>('/equipment', inBusiness(req)).catch(relay);
    const owner = await isOwner(req, res);
    res.json(owner ? all : all.map(withoutMoney));
  });

  /** How much waits for the staff: reports to settle, and kinds whose maintenance is late or due soon. */
  api.get('/equipment-attention', async (req, res) => {
    const [reports, all] = await Promise.all([
      booking.get<Json[]>('/equipment-reports', inBusiness(req)), booking.get<Json[]>('/equipment', inBusiness(req)),
    ]).catch(relay) as [Json[], Json[]];
    const soon = plusDays(today(), SOON);
    res.json({ reports: reports.length, maintenance: all.filter((e) => !e.archived && e.maintenanceDue && e.maintenanceDue <= soon).length });
  });

  /** What it cost and is worth on a day (default: today), kind by kind. */
  api.get('/equipment-value', ownerOnly, async (req, res) => {
    res.json(await booking.get('/equipment-value', inBusiness(req, { query: { on: optionalDate(req.query.on) } })).catch(relay));
  });

  api.post('/equipment', async (req, res) => {
    await noMoney(req, res);
    const body = described(req.body);
    res.status(201).json(await seen(req, res, await booking.put<Json>(`/equipment/${randomUUID()}`, inBusiness(req, { body })).catch(relay)));
  });

  /** One, with its history (the latest lines first), or that of one of its pieces. */
  api.get('/equipment/:id', async (req, res) => {
    const id = uuid(req.params.id);
    const piece = text(req.query.piece);
    if (piece != null && !/^\d{1,6}$/.test(piece)) throw problem(400, 'The request is not valid.');
    const [equipment, entries] = await Promise.all([
      booking.get<Json>(`/equipment/${id}`, inBusiness(req)),
      booking.get<Json[]>(`/equipment/${id}/entries`, inBusiness(req, piece == null ? {} : { query: { piece } })),
    ]).catch(relay) as [Json, Json[]];
    // who did it by name: accounts stay here
    const owner = await isOwner(req, res);
    res.json({
      ...(owner ? equipment : withoutMoney(equipment)),
      entries: entries.map(({ cost, ...e }) => ({ ...e, by: e.by?.name ?? null, ...(owner && { cost }) })),
    });
  });

  api.put('/equipment/:id', async (req, res) => {
    const id = uuid(req.params.id);
    await noMoney(req, res);
    const body = described(req.body);
    // pta-booking registers an unknown id: only change one that exists
    await booking.get(`/equipment/${id}`, inBusiness(req)).catch(relay);
    res.json(await seen(req, res, await booking.put<Json>(`/equipment/${id}`, inBusiness(req, { body })).catch(relay)));
  });

  api.delete('/equipment/:id', async (req, res) => {
    await booking.delete(`/equipment/${uuid(req.params.id)}`, inBusiness(req)).catch(relay);
    res.status(204).end();
  });

  /** Changes the counts, or notes a use. */
  api.post('/equipment/:id/entries', async (req, res) => {
    const id = uuid(req.params.id);
    await noMoney(req, res);
    const bought = { bought: bodyDate(req.body?.bought) ?? undefined, price: bodyNumber(req.body?.price) };
    const body = { ...change(req.body), ...bought, by: await by(req, res) };
    res.status(201).json(await seen(req, res, await booking.post<Json>(`/equipment/${id}/entries`, inBusiness(req, { body })).catch(relayCount)));
  });

  /** All of it was maintained, today by default. */
  api.post('/equipment/:id/maintenance', async (req, res) => {
    const id = uuid(req.params.id);
    await noMoney(req, res);
    const body = {
      day: bodyDate(req.body?.day), note: bodyText(req.body?.note)?.trim() || null, cost: bodyNumber(req.body?.cost), by: await by(req, res),
    };
    res.status(201).json(await seen(req, res, await booking.post<Json>(`/equipment/${id}/maintenance`, inBusiness(req, { body })).catch(relayCount)));
  });

  /** When some of those of no known purchase were bought, and what one cost. */
  api.post('/equipment/:id/purchases', ownerOnly, async (req, res) => {
    const body = { quantity: whole(req.body?.quantity), bought: bodyDate(req.body?.bought), price: bodyNumber(req.body?.price) };
    res.status(201).json(await booking.post(`/equipment/${uuid(req.params.id)}/purchases`, inBusiness(req, { body })).catch(relayCount));
  });

  api.put('/equipment/:id/purchases/:purchase', ownerOnly, async (req, res) => {
    const body = { bought: bodyDate(req.body?.bought), price: bodyNumber(req.body?.price) };
    const path = `/equipment/${uuid(req.params.id)}/purchases/${uuid(req.params.purchase as string)}`;
    res.json(await booking.put(path, inBusiness(req, { body })).catch(relay));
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
    ...(b.pieces != null && { pieces: numbers(b.pieces) }),
  };
}

function numbers(value: unknown): number[] {
  if (!Array.isArray(value) || value.length > 500) throw problem(400, 'The request is not valid.');
  return value.map(whole);
}

/** Too few there: by its code, as the page says it in the user's language. */
function relayCount(f: unknown): never {
  if (f instanceof ServiceError && f.code() === 'NotEnoughEquipment') throw problem(409, f.detail() ?? 'There are not so many.', f.code());
  return relay(f);
}
