import express, { type Router } from 'express';
import {
  bodyDate, bodyNumber, bodyText, bodyTexts, bodyUuid, flag, list, problem, relayDetail, text, today, uuid,
} from '@pta/portal-kit';
import { sendFile } from './files.ts';
import { compareIgnoringCase, inBusiness, type Json, type Services } from './services.ts';

const UNAVAILABLE = 'The articles are temporarily unavailable.';
const PACKS_UNAVAILABLE = 'The packs of exercises are temporarily unavailable.';
/** The largest file of a digital product (pta-shopping's rule). */
export const MAX_FILE = 25 * 1024 * 1024;
/** Sending or reading such a file, in milliseconds. */
const FILE_TIMEOUT = 60_000;

/** An article as the back office shows and edits it; onSale: whether it is on sale today. */
export function articleView(a: Json, day: string): Json {
  const from = a.validity?.from ?? null;
  const to = a.validity?.to ?? null;
  const c = a.course;
  return {
    id: a.id?.id ?? null,
    name: a.name?.content ?? null,
    description: a.description?.content ?? null,
    validFrom: from,
    validTo: to,
    price: a.price?.value ?? null,
    profile: names(a.profile),
    grants: names(a.grants),
    quotaMin: a.quota?.min ?? null,
    quotaMax: a.quota?.max ?? null,
    course: c == null ? null : {
      objectives: c.objectives ?? null, level: c.level ?? null, prerequisites: c.prerequisites ?? null,
      whatToBring: c.whatToBring ?? null, cancellationHours: c.cancellationHours ?? null,
    },
    onSale: from != null && from <= day && (to == null || to >= day),
    program: a.program ?? null,
    soldOut: a.soldOut === true,
    pack: a.pack ?? null,
    contents: a.contents ?? [],
    // to whom a product, digital product or pack is offered: changed on the marketplace page
    clients: a.market?.clients !== false,
    businessPrice: a.market?.businessPrice ?? null,
    translations: a.translations ?? {},
  };
}

/** pta-shopping's representation; a quota without minimum nor maximum, or an empty course, is left out. */
function toArticle(input: Json): Json {
  const course = input.course;
  const objectives = course == null ? undefined : bodyTexts(course.objectives);
  const hasCourse = course != null && (course.level != null || course.prerequisites != null || course.whatToBring != null
    || course.cancellationHours != null || (objectives != null && objectives.length > 0));
  return {
    name: { content: input.name.trim() },
    description: { content: input.description.trim() },
    validity: { from: input.validFrom, to: input.validTo },
    price: { value: input.price },
    profile: tags(input.profile),
    grants: tags(input.grants),
    quota: input.quotaMin == null && input.quotaMax == null ? null : { min: input.quotaMin, max: input.quotaMax },
    course: hasCourse ? {
      objectives: objectives ?? [], level: bodyText(course.level), prerequisites: bodyText(course.prerequisites),
      whatToBring: bodyText(course.whatToBring), cancellationHours: bodyNumber(course.cancellationHours),
    } : null,
    program: input.program,
    pack: input.pack,
    // left out: the shop keeps what it knows
    soldOut: input.soldOut,
    // left out (not {}): the shop keeps those it has
    translations: input.translations,
  };
}

/**
 * How the article is booked as an appointment (duration, formats, people), which the form does not show: kept as it
 * is, unless the article stops being a session or becomes a group class.
 */
function keptAppointment(before: Json, profile: Json[]): Json | null {
  const after = new Set(profile.map((t) => t.name));
  const becomesGroupClass = after.has('COURSE') && !names(before.profile).includes('COURSE');
  return after.has('SESSION') && !becomesGroupClass ? before.appointment ?? null : null;
}

/** The words translated, by language, undefined when absent; the blank ones are left out by the shop. */
function translationsOf(value: unknown): Json | undefined {
  if (value == null) return undefined;
  if (typeof value !== 'object' || Array.isArray(value)) throw problem(400, 'The request is not valid.');
  return Object.fromEntries(Object.entries(value as Json).map(([language, words]) => {
    if (!/^[a-z]{2}$/.test(language) || words == null || typeof words !== 'object') throw problem(400, 'The request is not valid.');
    return [language, { name: bodyText(words.name), description: bodyText(words.description),
      objectives: bodyTexts(words.objectives), level: bodyText(words.level),
      prerequisites: bodyText(words.prerequisites), whatToBring: bodyText(words.whatToBring) }];
  }));
}

function names(tags: Json[] | null | undefined): string[] {
  return [...new Set((tags ?? []).map((t) => String(t.name)))].sort();
}

function tags(values: string[] | undefined): Json[] {
  return [...new Set((values ?? []).map((n) => n.trim()).filter((n) => n).map((n) => n.toUpperCase()))]
    .map((name) => ({ name }));
}

function required(body: unknown): Json {
  if (body == null || typeof body !== 'object') throw problem(400, 'Name, description, first day on sale and price are required.');
  const b = body as Json;
  const input = {
    name: bodyText(b.name), description: bodyText(b.description), validFrom: bodyDate(b.validFrom),
    validTo: bodyDate(b.validTo), price: bodyNumber(b.price), profile: bodyTexts(b.profile), grants: bodyTexts(b.grants),
    quotaMin: bodyNumber(b.quotaMin), quotaMax: bodyNumber(b.quotaMax), course: b.course, program: bodyUuid(b.program), pack: bodyUuid(b.pack),
    soldOut: typeof b.soldOut === 'boolean' ? b.soldOut : undefined, translations: translationsOf(b.translations),
  };
  if (!input.name?.trim() || !input.description?.trim() || input.validFrom == null || input.price == null) {
    throw problem(400, 'Name, description, first day on sale and price are required.');
  }
  if (input.price < 0) throw problem(400, 'The price cannot be negative.');
  if (input.validTo != null && input.validTo < input.validFrom) {
    throw problem(400, 'The last day on sale cannot be before the first one.');
  }
  return input;
}

/** The shop's articles: list, read, create, change, close or remove. */
export function shopRoutes(api: Router, services: Services): void {
  const shopping = services.shopping;
  const relay = (f: unknown) => { throw relayDetail(f, UNAVAILABLE); };

  /** Articles by name; with {@code tag}, those of these kinds (any of them). */
  api.get('/articles', async (req, res) => {
    const day = today();
    const all = await shopping.get<Json[]>('/articles', inBusiness(req, { query: { tag: list(req.query.tag) } })).catch(relay);
    res.json(all.map((a) => articleView(a, day))
      .sort((a, b) => (a.name == null ? (b.name == null ? 0 : 1) : b.name == null ? -1 : compareIgnoringCase(a.name, b.name))));
  });
  /** The business's programme templates (pta-training's), for a programme article to sell. */
  api.get('/articles/programs', async (req, res) => {
    const programs = await services.training.get<Json[]>('/programs', inBusiness(req, { query: { templates: true } }))
      .catch((f) => { throw relayDetail(f, 'The programmes are temporarily unavailable.'); });
    res.json(programs.map((p) => ({ id: String(p.id), title: String(p.title), weeks: typeof p.weeks === 'number' ? Math.trunc(p.weeks) : null }))
      .sort((a, b) => compareIgnoringCase(a.title, b.title)));
  });
  /** The business's packs of exercises (pta-training's), for an article to sell to its customers. */
  api.get('/articles/packs', async (req, res) => {
    const packs = await services.training.get<Json[]>('/packs', inBusiness(req)).catch((f) => { throw relayDetail(f, PACKS_UNAVAILABLE); });
    res.json(packs.map((p) => ({ id: String(p.id), title: p.title ?? {}, exercises: Array.isArray(p.exercises) ? p.exercises.length : 0 })));
  });

  // what a digital product gives access to: files, and links to videos hosted elsewhere
  api.post('/articles/:id/contents/files', express.raw({ type: () => true, limit: MAX_FILE }), async (req, res) => {
    const id = uuid(req.params.id);
    if (!Buffer.isBuffer(req.body) || req.body.length === 0) throw problem(400, 'The file is empty.');
    res.status(201).json(await shopping.post(`/articles/${id}/contents/files`, inBusiness(req, {
      query: { name: text(req.query.name), title: text(req.query.title) }, timeout: FILE_TIMEOUT,
      bytes: { contentType: 'application/octet-stream', data: req.body } })).catch(relay));
  });
  api.post('/articles/:id/contents/links', async (req, res) => {
    const id = uuid(req.params.id);
    const link = { title: bodyText(req.body?.title), url: bodyText(req.body?.url) };
    res.status(201).json(await shopping.post(`/articles/${id}/contents/links`, inBusiness(req, { body: link })).catch(relay));
  });
  /** One of its files, as the customers who bought it open it. */
  api.get('/articles/:id/contents/:content', async (req, res) => {
    const id = uuid(req.params.id);
    const content = uuid(req.params.content);
    const file = await shopping.bytes(`/articles/${id}/contents/${content}`, inBusiness(req, { timeout: FILE_TIMEOUT })).catch(relay);
    sendFile(req, res, file!);
  });
  api.delete('/articles/:id/contents/:content', async (req, res) => {
    const id = uuid(req.params.id);
    const content = uuid(req.params.content);
    await shopping.delete(`/articles/${id}/contents/${content}`, inBusiness(req)).catch(relay);
    res.status(204).end();
  });
  api.get('/articles/:id', async (req, res) => {
    const id = uuid(req.params.id);
    res.json(articleView(await shopping.get(`/articles/${id}`, inBusiness(req)).catch(relay), today()));
  });
  api.post('/articles', async (req, res) => {
    const article = toArticle(required(req.body));
    const ref = await shopping.post<Json>('/articles', inBusiness(req, { body: article })).catch(relay);
    const id = ref?.id?.id ?? ref?.id;
    res.status(201).json(articleView(await shopping.get(`/articles/${id}`, inBusiness(req)).catch(relay), today()));
  });
  api.put('/articles/:id', async (req, res) => {
    const id = uuid(req.params.id);
    const article = toArticle(required(req.body));
    // the shop replaces every value of the article
    const before = await shopping.get<Json>(`/articles/${id}`, inBusiness(req)).catch(relay);
    article.appointment = keptAppointment(before, article.profile);
    await shopping.put(`/articles/${id}`, inBusiness(req, { body: article })).catch(relay);
    res.json(articleView(await shopping.get(`/articles/${id}`, inBusiness(req)).catch(relay), today()));
  });
  /**
   * Closes the article (no longer on sale, kept for the subscriptions holding it); {@code force}: removes it, but a
   * digital product customers bought: they open it for good.
   */
  api.delete('/articles/:id', async (req, res) => {
    const id = uuid(req.params.id);
    const force = flag(req.query.force);
    if (force) {
      const article = await shopping.get<Json>(`/articles/${id}`, inBusiness(req)).catch(relay);
      if (article.contents?.length && (await services.invoicing.get<Json>(`/articles/${id}/sold`, inBusiness(req)).catch(relay)).sold !== false) {
        throw problem(409, 'Customers bought this product and still open it: close it instead of removing it.');
      }
    }
    await shopping.delete(`/articles/${id}`, inBusiness(req, { query: { force } })).catch(relay);
    res.status(204).end();
  });
}
