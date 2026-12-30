import express, { type Request, type Response, type Router } from 'express';
import { isStatus, list, problem, relayDetail, type Service, tenantOf, text, uuid } from '@pta/portal-kit';
import { customerName, isFormer } from './agenda.ts';
import type { Coach } from './coach.ts';
import { relayCoded } from './refusals.ts';

type Json = Record<string, any>;
const PICTURE_TYPES = ['image/jpeg', 'image/png', 'image/webp'];
/** What a coach completes in a review, and which profile they read. */
const REVIEW = new Set(['goals', 'level', 'sessionsPerWeek', 'minutesPerSession', 'equipment', 'conditions', 'injuries',
  'medications', 'notes', 'reviewNotes', 'read']);

const blank = (value: unknown) => {
  const t = text(value);
  return t == null || !t.trim() ? undefined : t;
};

/** The search of exercises: blank criteria left out. */
function criteria(req: Request) {
  const equipment = list(req.query.equipment);
  return {
    q: blank(req.query.q), level: blank(req.query.level), equipment: equipment.length ? equipment : undefined,
    muscle: blank(req.query.muscle), goal: blank(req.query.goal),
  };
}

function object(body: unknown, missing: string): Json {
  if (body == null || typeof body !== 'object' || Array.isArray(body)) throw problem(400, missing);
  return body as Json;
}

/** A picture from pta-training, as the browser may keep it a day. */
async function sendPicture(res: Response, training: Service, path: string, tenant: string, relay: (f: unknown) => never) {
  const picture = await training.bytes(path, { tenant }).catch(relay);
  res.set({ 'Content-Type': picture.contentType, 'Cache-Control': 'private, max-age=86400', 'X-Content-Type-Options': 'nosniff' })
    .send(picture.data);
}

/**
 * The business's exercise library and the exercises other businesses share (pta-training's), its programmes and its
 * clients' training profiles, for its coaches. Health data: only in a business the coach coaches for.
 */
export function trainingRoutes(api: Router, coachOf: (req: Request, res: Response) => Coach, training: Service, customers: Service): void {
  const relayWith = (unavailable: string) => (f: unknown): never => { throw relayDetail(f, unavailable); };
  const library = relayWith('The library is temporarily unavailable.');
  const marketplace = relayWith('The marketplace is temporarily unavailable.');
  /** One of another business's, which it may have withdrawn since the list was read. */
  const shared = (f: unknown): never => {
    if (isStatus(f, 404)) throw problem(404, 'This exercise is no longer shared.', 'ExerciseNotShared');
    throw relayCoded(f, 'The marketplace is temporarily unavailable.');
  };
  const programmes = relayWith('Programmes are temporarily unavailable.');
  const profiles = relayWith('Training profiles are temporarily unavailable.');
  const pictures = express.raw({ type: PICTURE_TYPES, limit: '6mb' });

  /** {@code owner} and {@code copiedFrom} (slugs) get their businesses' names alongside. */
  async function named(coach: Coach, exercises: Json[]): Promise<Json[]> {
    const slugs = [...new Set(exercises.flatMap((e) => [e.owner, e.copiedFrom]).filter((s) => s != null).map(String))];
    const names = new Map((await Promise.all(slugs.map((s) => coach.business(s)))).map((b) => [b.id, b.name]));
    return exercises.map((e) => ({
      ...e,
      ...(e.owner != null ? { ownerName: names.get(String(e.owner)) } : {}),
      ...(e.copiedFrom != null ? { copiedFromName: names.get(String(e.copiedFrom)) } : {}),
    }));
  }
  const namedOne = async (coach: Coach, exercise: Json) => (await named(coach, [exercise]))[0];

  // the library
  /** The words exercises are described with. */
  api.get('/library/vocabulary', async (req, res) => {
    res.json(await training.get('/platform/vocabulary', { tenant: tenantOf(req) }).catch(library));
  });
  api.get('/library/exercises', async (req, res) => {
    const query = { ...criteria(req), visibility: blank(req.query.visibility) };
    const found = await training.get<Json[]>('/exercises', { tenant: tenantOf(req), query }).catch(library);
    res.json(await named(coachOf(req, res), found));
  });
  api.get('/library/exercises/:id', async (req, res) => {
    const id = uuid(req.params.id);
    res.json(await namedOne(coachOf(req, res), await training.get(`/exercises/${id}`, { tenant: tenantOf(req) }).catch(library)));
  });
  /** A new exercise, by the signed-in coach. */
  api.post('/library/exercises', async (req, res) => {
    const written = { ...object(req.body, 'The exercise is required.'), author: await coachOf(req, res).account() };
    res.status(201).json(await training.post('/exercises', { tenant: tenantOf(req), body: written }).catch(library));
  });
  api.put('/library/exercises/:id', async (req, res) => {
    const id = uuid(req.params.id);
    const exercise = object(req.body, 'The exercise is required.');
    res.json(await training.put(`/exercises/${id}`, { tenant: tenantOf(req), body: exercise }).catch(library));
  });
  api.delete('/library/exercises/:id', async (req, res) => {
    const id = uuid(req.params.id);
    await training.delete(`/exercises/${id}`, { tenant: tenantOf(req) }).catch(library);
    res.status(204).end();
  });
  api.post('/library/exercises/:id/pictures', pictures, async (req, res) => {
    const id = uuid(req.params.id);
    const type = req.headers['content-type']?.split(';')[0].trim().toLowerCase();
    if (!type || !PICTURE_TYPES.includes(type) || !Buffer.isBuffer(req.body)) throw problem(415, 'A JPEG, PNG or WebP picture, please.');
    res.status(201).json(await training.post(`/exercises/${id}/pictures`,
      { tenant: tenantOf(req), bytes: { contentType: type, data: req.body } }).catch(library));
  });
  api.get('/library/exercises/:id/pictures/:name', async (req, res) => {
    const id = uuid(req.params.id);
    await sendPicture(res, training, `/exercises/${id}/pictures/${encodeURIComponent(req.params.name)}`, tenantOf(req), library);
  });
  api.delete('/library/exercises/:id/pictures/:name', async (req, res) => {
    const id = uuid(req.params.id);
    await training.delete(`/exercises/${id}/pictures/${encodeURIComponent(req.params.name)}`, { tenant: tenantOf(req) }).catch(library);
    res.status(204).end();
  });

  // what other businesses share
  api.get('/marketplace', async (req, res) => {
    const found = await training.get<Json[]>('/marketplace', { tenant: tenantOf(req), query: criteria(req) }).catch(marketplace);
    res.json(await named(coachOf(req, res), found));
  });
  api.post('/marketplace/:id/use', async (req, res) => {
    const id = uuid(req.params.id);
    res.json(await namedOne(coachOf(req, res), await training.post(`/marketplace/${id}/use`, { tenant: tenantOf(req) }).catch(shared)));
  });
  api.post('/marketplace/:id/copy', async (req, res) => {
    const id = uuid(req.params.id);
    const coach = coachOf(req, res);
    const copy = await training.post(`/marketplace/${id}/copy`, { tenant: tenantOf(req), body: { author: await coach.account() } })
      .catch(shared);
    res.status(201).json(await namedOne(coach, copy));
  });
  api.get('/marketplace/:id/pictures/:name', async (req, res) => {
    const id = uuid(req.params.id);
    await sendPicture(res, training, `/marketplace/${id}/pictures/${encodeURIComponent(req.params.name)}`, tenantOf(req), marketplace);
  });

  // programmes
  /** A client's (newest first), or the templates, or all of them; each with its client's name. */
  api.get('/programs', async (req, res) => {
    const query = {
      customer: req.query.customer === undefined ? undefined : uuid(req.query.customer),
      templates: text(req.query.templates)?.toLowerCase() === 'true' ? true : undefined,
      status: blank(req.query.status),
    };
    const here = tenantOf(req);
    const found = await training.get<Json[]>('/programs', { tenant: here, query }).catch(programmes);
    const ids = [...new Set(found.map((p) => p.customer).filter((c) => c != null).map(String))];
    const names = new Map(await Promise.all(ids.map(async (id) => {
      try {
        const c = await customers.get<Json>(`/customers/${encodeURIComponent(id)}`, { tenant: here });
        return [id, isFormer(c) ? { former: true } : { customerName: customerName(c).trim() || undefined }] as const;
      } catch {
        return [id, {}] as const;
      }
    })));
    res.json(found.map((p) => (p.customer == null ? p : { ...p, ...names.get(String(p.customer)) })));
  });
  api.get('/programs/:id', async (req, res) => {
    const id = uuid(req.params.id);
    res.json(await training.get(`/programs/${id}`, { tenant: tenantOf(req) }).catch(programmes));
  });
  api.post('/programs', async (req, res) => {
    const written = { ...object(req.body, 'The programme is required.'), author: await coachOf(req, res).account() };
    res.status(201).json(await training.post('/programs', { tenant: tenantOf(req), body: written }).catch(programmes));
  });
  api.put('/programs/:id', async (req, res) => {
    const id = uuid(req.params.id);
    const programme = object(req.body, 'The programme is required.');
    res.json(await training.put(`/programs/${id}`, { tenant: tenantOf(req), body: programme }).catch(programmes));
  });
  /** A draft copy, for a client ({@code customer}) or as another template. */
  api.post('/programs/:id/copy', async (req, res) => {
    const id = uuid(req.params.id);
    const written: Json = {};
    if (req.body?.customer != null) written.customer = req.body.customer;
    written.author = await coachOf(req, res).account();
    res.status(201).json(await training.post(`/programs/${id}/copy`, { tenant: tenantOf(req), body: written }).catch(programmes));
  });
  api.delete('/programs/:id', async (req, res) => {
    const id = uuid(req.params.id);
    await training.delete(`/programs/${id}`, { tenant: tenantOf(req) }).catch(programmes);
    res.status(204).end();
  });

  // clients' training profiles
  /** The business: the request's, or another the coach coaches for; else 404. */
  async function businessOf(coach: Coach, req: Request): Promise<string> {
    const asked = text(req.query.business);
    if (asked == null || !asked.trim() || asked === coach.here()) return coach.here();
    if (!(await coach.coaches(asked))) throw problem(404, 'Not a client of a business you coach for.');
    return asked;
  }
  const nameOf = async (business: string, id: string): Promise<{ name: string | null; former?: true }> => {
    try {
      const c = await customers.get<Json>(`/customers/${id}`, { tenant: business });
      return isFormer(c) ? { name: null, former: true } : { name: customerName(c).trim() || null };
    } catch {
      return { name: null };
    }
  };

  /** The request's business's profiles not reviewed yet, the oldest first, with their client's name. */
  api.get('/profiles/to-review', async (req, res) => {
    const here = tenantOf(req);
    const found = await training.get<Json[]>('/anamneses/to-review', { tenant: here }).catch(profiles);
    res.json(await Promise.all(found.map(async (a) => {
      const id = uuid(a.customer);
      return { customer: id, ...await nameOf(here, id), submittedAt: a.submittedAt, doctorFirst: a.doctorFirst };
    })));
  });
  /** A client's profile: who they are, their current version (none: absent), its history and how the library fits them. */
  api.get('/profiles/:customer', async (req, res) => {
    const customer = uuid(req.params.customer);
    const b = await businessOf(coachOf(req, res), req);
    const [c, anamnesis, history, fittings] = await Promise.all([
      customers.get<Json>(`/customers/${customer}`, { tenant: b }).catch(() => null),
      training.get<Json>(`/customers/${customer}/anamnesis`, { tenant: b }).catch((f) => (isStatus(f, 404) ? null : Promise.reject(f))),
      training.get<Json[]>(`/customers/${customer}/anamnesis/history`, { tenant: b }),
      training.get<Json[]>(`/customers/${customer}/exercises`, { tenant: b }).catch((f) => (isStatus(f, 404) ? [] : Promise.reject(f))),
    ]).catch(profiles);
    const view: Json = { customer, business: b };
    if (c != null && isFormer(c)) {
      view.former = true;
    } else if (c != null) {
      view.name = customerName(c).trim() || null;
      if (c.email != null) view.email = c.email.address;
      if (c.phone != null) view.phone = c.phone.number;
    }
    if (anamnesis != null) view.anamnesis = anamnesis;
    view.history = history.map((version) => Object.fromEntries(['version', 'submittedAt', 'review', 'doctorFirst', 'reviewed']
      .filter((k) => version[k] != null).map((k) => [k, version[k]])));
    view.fittings = fittings;
    res.json(view);
  });
  /** The coach's review, completing the profile; they are its reviewer. */
  api.post('/profiles/:customer/review', async (req, res) => {
    const customer = uuid(req.params.customer);
    const review = object(req.body, 'The review is required.');
    const coach = coachOf(req, res);
    const written: Json = {};
    for (const [k, v] of Object.entries(review)) if (REVIEW.has(k)) written[k] = v;
    written.coach = await coach.account();
    const b = await businessOf(coach, req);
    res.json(await training.post(`/customers/${customer}/anamnesis/review`, { tenant: b, body: written }).catch(profiles));
  });
}
