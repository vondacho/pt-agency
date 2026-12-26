import type { Request } from 'express';
import type { Services } from './services.ts';

type Json = Record<string, any>;
/** A text by language, without the languages it is not translated in. */
export type Texts = Record<string, string>;

/** Not to keep the sessions waiting for a nicety. */
const TITLES_TIMEOUT = 1500;

function by(article: Json | undefined, field: 'name' | 'description'): Texts | undefined {
  const texts = Object.entries<Json>(article?.translations ?? {}).filter(([, t]) => t?.[field]).map(([l, t]) => [l, t[field]]);
  return texts.length ? Object.fromEntries(texts) : undefined;
}
/** The article's name in its other languages; undefined when it has none. */
export const namesOf = (article: Json | undefined) => by(article, 'name');
/** The article's description in its other languages; undefined when it has none. */
export const descriptionsOf = (article: Json | undefined) => by(article, 'description');

/** A course's texts in one language, without those not translated. */
export interface CourseTexts { objectives?: string[]; level?: string; prerequisites?: string; whatToBring?: string }

/** The course's texts in the article's other languages; undefined when it has none. */
export function courseTextsOf(article: Json | undefined): Record<string, CourseTexts> | undefined {
  const texts = Object.entries<Json>(article?.translations ?? {})
    .map(([l, t]): [string, CourseTexts] => [l, {
      ...(t?.objectives?.length && { objectives: t.objectives }), ...(t?.level && { level: t.level }),
      ...(t?.prerequisites && { prerequisites: t.prerequisites }), ...(t?.whatToBring && { whatToBring: t.whatToBring }),
    }])
    .filter(([, t]) => Object.keys(t).length > 0);
  return texts.length ? Object.fromEntries(texts) : undefined;
}

const key = (name: unknown) => String(name ?? '').trim().toLowerCase();

/**
 * The session with its title in the other languages ({@code titles}): those of the article named the same. A title of
 * the session's own is no article's name: it stays as written.
 */
export function withTitles(session: Json, articles: Json[]): Json {
  const titles = namesOf(articles.find((a) => a.name?.content && key(a.name.content) === key(session?.title)));
  return titles ? { ...session, titles } : session;
}

/** The sessions with their titles in the other languages; as they are when the catalogue cannot be read. */
export async function translated(services: Services, req: Request, sessions: Json[]): Promise<Json[]> {
  if (!sessions.length) return sessions;
  const articles = await services.shopping
    .get<Json[]>('/articles', services.of(req, { query: { tag: ['SESSION'], onSale: false }, timeout: TITLES_TIMEOUT }))
    .catch(() => []);
  return sessions.map((s) => withTitles(s, articles));
}
