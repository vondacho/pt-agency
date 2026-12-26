import { lang } from './i18n';

/** A text of the business by language, where it is translated. */
export type Texts = Partial<Record<string, string>>;

/** What the business wrote, in the current language if it is translated, else as written. */
export function translated(own: string, others?: Texts | null): string {
  return others?.[lang()] || own;
}

/** A session's title: its article's name in the current language, or the title given to the session. */
export function titleOf(session: { title: string; titles?: Texts | null }): string {
  return translated(session.title, session.titles);
}
