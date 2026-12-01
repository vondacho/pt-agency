import { signal } from '@angular/core';

import { en } from './en';
import { es } from './es';
import { fr } from './fr';
import { pt } from './pt';

/**
 * The languages of the site: French, English, Spanish and Portuguese. The choice is kept in the browser (localStorage); until
 * then the browser's language is used, English when it is none of them.
 *
 * {@link t} and {@link locale} read a signal: templates, computed values and resources follow a change of language.
 */
export type Lang = 'fr' | 'en' | 'es' | 'pt';
export const LANGS: readonly Lang[] = ['fr', 'en', 'es', 'pt'];

/** The same keys as the English messages, each language's own words. */
export type Messages<T = typeof en> = { [K in keyof T]: T[K] extends string ? string : Messages<T[K]> };

/** `home.title`, `nav.sessions`… every message of the English dictionary. */
export type Key<T = typeof en, P extends string = ''> = {
  [K in keyof T & string]: T[K] extends string ? `${P}${K}` : Key<T[K], `${P}${K}.`>;
}[keyof T & string];

/** `shop.sessions` for `shop.sessions.one` and `shop.sessions.other`: a message depending on a count. */
export type PluralKey = Key extends infer K ? (K extends `${infer P}.one` ? P : never) : never;

const DICTIONARIES: Record<Lang, Messages> = { fr, en, es, pt };
/** For dates and prices: Swiss French, British English, Spanish, European Portuguese. */
const LOCALES: Record<Lang, string> = { fr: 'fr-CH', en: 'en-GB', es: 'es-ES', pt: 'pt-PT' };
/** The language's own name, for the language switch. */
export const LANG_NAMES: Record<Lang, string> = { fr: 'Français', en: 'English', es: 'Español', pt: 'Português' };

const KEY = 'pta-lang';
const current = signal<Lang>(initial());
apply(current());

/** The language in effect. */
export const lang = current.asReadonly();

/** The locale of the language, for Intl formats. */
export function locale(): string {
  return LOCALES[current()];
}

/** The message in the current language, with `{name}` placeholders replaced by the params. */
export function t(key: Key, params?: Record<string, string | number>): string {
  const message = lookup(DICTIONARIES[current()], key) ?? lookup(en, key) ?? key;
  return params ? message.replace(/\{(\w+)\}/g, (all, name: string) => (name in params ? String(params[name]) : all)) : message;
}

/** The message for the count (`one` or `other`, by the language's rules), with `{n}` and the params replaced. */
export function tp(key: PluralKey, n: number, params?: Record<string, string | number>): string {
  const form = new Intl.PluralRules(locale()).select(n) === 'one' ? 'one' : 'other';
  return t(`${key}.${form}` as Key, { n, ...params });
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

function lookup(messages: object, key: string): string | undefined {
  const value = key.split('.').reduce<unknown>((node, part) => (node as Record<string, unknown> | undefined)?.[part], messages);
  return typeof value === 'string' ? value : undefined;
}

function initial(): Lang {
  try {
    const kept = localStorage.getItem(KEY);
    if (isLang(kept)) return kept;
  } catch {
    // no storage
  }
  const browser = (typeof navigator !== 'undefined' ? navigator.language : '').slice(0, 2).toLowerCase();
  return isLang(browser) ? browser : 'en';
}

function isLang(value: unknown): value is Lang {
  return value === 'fr' || value === 'en' || value === 'es' || value === 'pt';
}

function apply(value: Lang): void {
  if (typeof document !== 'undefined') document.documentElement.lang = value;
}
