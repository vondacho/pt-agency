import { computed, signal } from '@angular/core';

/**
 * The language of the pages: French, English, Spanish, Portuguese or German; each business offers some of them
 * ({@link configure}). The choice is kept in the browser (localStorage); until then the browser's language is used, the
 * business's default language when the browser's is not offered.
 *
 * What the pages say is each portal's own: its `i18n/i18n.ts` gives its dictionaries to {@link speaks}, which makes its
 * `t` and `tp`. These and {@link locale} read a signal: templates and computed values follow a change of language.
 */
export type Lang = 'fr' | 'en' | 'es' | 'pt' | 'de';
/** Every language the portals speak. */
export const LANGS: readonly Lang[] = ['fr', 'en', 'es', 'pt', 'de'];

/** The same keys as the English messages, each language's own words. */
export type Messages<T> = { [K in keyof T]: T[K] extends string ? string : Messages<T[K]> };

/** `home.title`, `nav.sessions`… every message of the English dictionary. */
export type Key<T, P extends string = ''> = {
  [K in keyof T & string]: T[K] extends string ? `${P}${K}` : Key<T[K], `${P}${K}.`>;
}[keyof T & string];

/** `shop.sessions` for `shop.sessions.one` and `shop.sessions.other`: a message depending on a count. */
export type PluralKey<T> = Key<T> extends infer K ? (K extends `${infer P}.one` ? P : never) : never;

/** What replaces the placeholders of a message, by their names. */
export type Values = Record<string, string | number>;

/** For dates and numbers: Swiss French, British English, Spanish, European Portuguese, Swiss German. */
const LOCALES: Record<Lang, string> = { fr: 'fr-CH', en: 'en-GB', es: 'es-ES', pt: 'pt-PT', de: 'de-CH' };

/** The language's own name, for the language switch. */
export const LANG_NAMES: Record<Lang, string> = { fr: 'Français', en: 'English', es: 'Español', pt: 'Português', de: 'Deutsch' };

const KEY = 'pta-lang';
const offered = signal<readonly Lang[]>(LANGS);
const fallback = signal<Lang>('en');
const current = signal<Lang>(initial());
apply(current());

/** The languages the business offers, in the order of the language switch. */
export const languages = offered.asReadonly();

/** The language the business's own words are in, unless translated. */
export const defaultLanguage = fallback.asReadonly();

/** The business's languages and default language; the current language is chosen again among them. */
export function configure(langs: readonly string[] | null | undefined, defaultLang: string | null | undefined): void {
  const valid = (langs ?? []).filter(isLang);
  offered.set(valid.length ? valid : LANGS);
  fallback.set(isLang(defaultLang) && offered().includes(defaultLang) ? defaultLang : offered()[0]);
  current.set(initial());
  apply(current());
}

/** True while more than one language is offered: the switch is shown. */
export const multilingual = computed(() => offered().length > 1);

/** The language in effect. */
export const lang = current.asReadonly();

/** The locale of the language, for Intl formats. */
export function locale(): string {
  return LOCALES[current()];
}

/** What a portal may add to its dictionaries. */
export interface Speech {
  /** the business's own wording, per language, over the portal's: any messages said otherwise, nested the same */
  own?: () => Partial<Record<Lang, object>>;
  /** what every message may name, e.g. `{brand}` */
  values?: () => Values;
}

/** The dictionaries of the portal whose pages these are. */
let spoken: { dictionaries: Partial<Record<Lang, object>> } & Speech = { dictionaries: {} };

/** The portal's dictionaries: the English one, whose keys the others have too. Gives its `t` and `tp`. */
export function speaks<T extends object>(en: T, others: Record<Exclude<Lang, 'en'>, Messages<T>>, speech: Speech = {}) {
  spoken = { dictionaries: { ...others, en }, ...speech };
  return {
    /** The message in the current language, with `{name}` placeholders replaced by the params. */
    t: (key: Key<T>, params?: Values): string => say(key, params),
    /** The message for the count (`one` or `other`, by the language's rules), with `{n}` and the params replaced. */
    tp: (key: PluralKey<T>, n: number, params?: Values): string =>
      say(`${key}.${new Intl.PluralRules(locale()).select(n) === 'one' ? 'one' : 'other'}`, { n, ...params }),
  };
}

/** A message of the portal's, for what the portals share. */
export function say(key: string, params?: Values): string {
  const own = spoken.own?.()[current()];
  const message = (own && lookup(own, key)) ?? lookup(spoken.dictionaries[current()], key) ?? lookup(spoken.dictionaries.en, key) ?? key;
  if (!message.includes('{')) return message;
  const values: Values = { ...spoken.values?.(), ...params };
  return message.replace(/\{(\w+)\}/g, (all, name: string) => (name in values ? String(values[name]) : all));
}

/** Whether the portal has such a message. */
export function speaksOf(key: string): boolean {
  return lookup(spoken.dictionaries.en, key) !== undefined;
}

/** Switches the language, and keeps it. */
export function setLang(value: Lang): void {
  current.set(value);
  try {
    localStorage.setItem(KEY, value);
  } catch {
    // storage unavailable (private mode): the choice lasts for this page only
  }
  apply(value);
}

/** Speaks this language, and keeps it for the pages that follow, unless the visitor chose one or it is not offered. */
export function suggestLang(value: unknown): void {
  if (isLang(value) && offered().includes(value) && !chosen()) setLang(value);
}

export function isLang(value: unknown): value is Lang {
  return (LANGS as readonly unknown[]).includes(value);
}

function lookup(messages: object | undefined, key: string): string | undefined {
  const value = key.split('.').reduce<unknown>((node, part) => (node as Record<string, unknown> | undefined)?.[part], messages);
  return typeof value === 'string' ? value : undefined;
}

/** The language kept in this browser, if it is offered. */
function chosen(): Lang | undefined {
  try {
    const kept = localStorage.getItem(KEY);
    return isLang(kept) && offered().includes(kept) ? kept : undefined;
  } catch {
    return undefined; // no storage
  }
}

function initial(): Lang {
  const kept = chosen();
  if (kept) return kept;
  const browser = (typeof navigator !== 'undefined' ? navigator.language : '').slice(0, 2).toLowerCase();
  return isLang(browser) && offered().includes(browser) ? browser : fallback();
}

function apply(value: Lang): void {
  if (typeof document !== 'undefined') document.documentElement.lang = value;
}
