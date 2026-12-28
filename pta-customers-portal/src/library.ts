import type { Request, Response, Router } from 'express';
import { isStatus, problem, relay, uuid } from '@pta/portal-kit';
import { sendFile } from './files.ts';
import type { Participant } from './participant.ts';
import type { Services } from './services.ts';
import { exerciseForTheClient } from './training.ts';
import { namesOf } from './translations.ts';

type Json = Record<string, any>;
const UNAVAILABLE = 'Your purchases are temporarily unavailable.';
/** Reading a large file from the shop, in milliseconds. */
const FILE_TIMEOUT = 60_000;

/**
 * What the signed-in participant bought to open here, for good: digital products (the shop's files, and links to videos
 * hosted elsewhere) and packs of exercises (pta-training's). A file or picture is served to who bought it only.
 */
export function libraryRoutes(api: Router, services: Services, participantOf: (req: Request, res: Response) => Promise<Participant>): void {
  const { shopping, invoicing, training } = services;
  const unavailable = (f: unknown) => { throw relay(f, () => null, UNAVAILABLE); };

  /** Their paid orders of digital products, not refunded, the latest first. */
  const digital = async (req: Request, customer: string) =>
    (await invoicing.get<Json[]>(`/customers/${customer}/orders`, services.of(req)).catch(unavailable))
      .filter((o) => o.digital === true && o.status === 'ACTIVATED');
  const packs = (req: Request, customer: string) => training.get<Json[]>(`/customers/${customer}/packs`, services.of(req)).catch(unavailable);

  /** Those products, with what each has to open. */
  const productsOf = async (req: Request, customer: string) => {
    const byArticle = new Map((await digital(req, customer)).map((o) => [String(o.article), o]));
    return Promise.all([...byArticle].map(async ([article, order]) => {
      // no longer in the shop: shown, with nothing to open
      const a = await shopping.get<Json>(`/articles/${article}`, services.of(req)).catch((f) => (isStatus(f, 404) ? undefined : unavailable(f)));
      return {
        id: article, name: a?.name?.content ?? order.articleName, names: namesOf(a), boughtAt: order.paidAt ?? order.createdAt,
        contents: (a?.contents ?? []).map((c: Json) => ({ id: c.id, title: c.title, url: c.url, contentType: c.contentType, size: c.size })),
      };
    }));
  };

  /** What they bought; {@code missing}: what could not be read, of products and packs. */
  api.get('/me/library', async (req, res) => {
    const id = (await participantOf(req, res)).requireLinked();
    // read apart: what cannot be read is said, and does not hide the rest
    const [products, bought] = await Promise.allSettled([productsOf(req, id), packs(req, id)]);
    if (products.status === 'rejected' && bought.status === 'rejected') throw products.reason;
    res.json({
      products: products.status === 'fulfilled' ? products.value : [],
      missing: [...(products.status === 'rejected' ? ['products'] : []), ...(bought.status === 'rejected' ? ['packs'] : [])],
      packs: (bought.status === 'fulfilled' ? bought.value : []).map((p) => ({ id: p.pack, title: p.title, description: p.description, boughtAt: p.at, exercises: (p.exercises ?? []).map(exerciseForTheClient) })),
    });
  });

  /** A file of a digital product they bought; any other is not theirs to open. */
  api.get('/me/library/products/:article/files/:content', async (req, res) => {
    const id = (await participantOf(req, res)).requireLinked();
    const article = uuid(req.params.article);
    const content = uuid(req.params.content);
    if (!(await digital(req, id)).some((o) => o.article === article)) throw problem(404, 'No such file.');
    const gone = (f: unknown) => { throw relay(f, (status) => (status === 404 ? 'No such file.' : null), UNAVAILABLE); };
    const file = (await shopping.get<Json>(`/articles/${article}`, services.of(req)).catch(gone)).contents?.find((c: Json) => c.id === content);
    if (file == null) throw problem(404, 'No such file.');
    sendFile(req, res, await shopping.bytes(`/articles/${article}/contents/${content}`, services.of(req, { timeout: FILE_TIMEOUT })).catch(gone), file.fileName);
  });

  /** A picture of an exercise of a pack they bought; any other is not theirs to see. */
  api.get('/me/library/exercises/:exercise/pictures/:name', async (req, res) => {
    const id = (await participantOf(req, res)).requireLinked();
    const exercise = uuid(req.params.exercise);
    if (!(await packs(req, id)).some((p) => (p.exercises ?? []).some((e: Json) => e.id === exercise))) throw problem(404, 'No such picture.');
    const picture = await training.bytes(`/exercises/${exercise}/pictures/${encodeURIComponent(req.params.name)}`, services.of(req))
      .catch((f) => { throw relay(f, (status) => (status === 404 ? 'No such picture.' : null), UNAVAILABLE); });
    res.set({ 'Content-Type': picture.contentType, 'Cache-Control': 'private, max-age=3600', 'X-Content-Type-Options': 'nosniff' })
      .send(picture.data);
  });
}
