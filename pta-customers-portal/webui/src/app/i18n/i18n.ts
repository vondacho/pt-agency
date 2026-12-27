import { computed, signal } from '@angular/core';

import { brand } from '../brand/brand';
import { de } from './de';

import { en } from './en';
import { es } from './es';
import { fr } from './fr';
import { pt } from './pt';

/**
 * The languages of the site: French, English, Spanish, Portuguese and German; each instance offers some of them
 * ({@link configure}, from its brand). The choice is kept in the browser (localStorage); until then the browser's
 * language is used, the instance's default language when the browser's is not offered.
 *
 * Messages may name the brand: `{brand}` is replaced by the instance's name.
 *
 * {@link t} and {@link locale} read a signal: templates, computed values and resources follow a change of language.
 */
export type Lang = 'fr' | 'en' | 'es' | 'pt' | 'de';
/** Every language the site speaks. */
export const LANGS: readonly Lang[] = ['fr', 'en', 'es', 'pt', 'de'];

/** The same keys as the English messages, each language's own words. */
export type Messages<T = typeof en> = { [K in keyof T]: T[K] extends string ? string : Messages<T[K]> };

/** `home.title`, `nav.sessions`… every message of the English dictionary. */
export type Key<T = typeof en, P extends string = ''> = {
  [K in keyof T & string]: T[K] extends string ? `${P}${K}` : Key<T[K], `${P}${K}.`>;
}[keyof T & string];

/** `shop.sessions` for `shop.sessions.one` and `shop.sessions.other`: a message depending on a count. */
export type PluralKey = Key extends infer K ? (K extends `${infer P}.one` ? P : never) : never;

const DICTIONARIES: Record<Lang, Messages> = { fr, en, es, pt, de };
/** The instance's own wording, per language, over the site's (see {@link override}). */
const overrides = signal<Partial<Record<Lang, object>>>({});
/** For dates and prices: Swiss French, British English, Spanish, European Portuguese, Swiss German. */
const LOCALES: Record<Lang, string> = { fr: 'fr-CH', en: 'en-GB', es: 'es-ES', pt: 'pt-PT', de: 'de-CH' };
/** The language's own name, for the language switch. */
export const LANG_NAMES: Record<Lang, string> = { fr: 'Français', en: 'English', es: 'Español', pt: 'Português', de: 'Deutsch' };

const KEY = 'pta-lang';
const offered = signal<readonly Lang[]>(LANGS);
const fallback = signal<Lang>('en');
const current = signal<Lang>(initial());
apply(current());

/** The languages this instance offers, in the order of the language switch. */
export const languages = offered.asReadonly();

/** The instance's languages and default language; the current language is chosen again among them. */
export function configure(langs: readonly string[], defaultLang: string): void {
  const valid = langs.filter(isLang);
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

/** The message in the current language, with `{name}` placeholders replaced by the params. */
export function t(key: Key, params?: Record<string, string | number>): string {
  const own = overrides()[current()];
  const message = (own && lookup(own, key)) ?? lookup(DICTIONARIES[current()], key) ?? lookup(en, key) ?? key;
  const values: Record<string, string | number> = { brand: brand().name, ...params };
  return message.includes('{') ? message.replace(/\{(\w+)\}/g, (all, name: string) => (name in values ? String(values[name]) : all)) : message;
}

/** The message for the count (`one` or `other`, by the language's rules), with `{n}` and the params replaced. */
export function tp(key: PluralKey, n: number, params?: Record<string, string | number>): string {
  const form = new Intl.PluralRules(locale()).select(n) === 'one' ? 'one' : 'other';
  return t(`${key}.${form}` as Key, { n, ...params });
}

/**
 * The instance's own wording: per language, any messages of the dictionaries said otherwise (same nesting, e.g.
 * `{"fr": {"home": {"title": "Danser avec Luisa"}}}`). Placeholders such as `{brand}` or `{n}` work the same.
 */
export function override(messages: Partial<Record<string, object>>): void {
  const valid: Partial<Record<Lang, object>> = {};
  for (const [key, value] of Object.entries(messages)) {
    if (isLang(key) && value && typeof value === 'object') valid[key] = value;
  }
  overrides.set(valid);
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

function lookup(messages: object, key: string): string | undefined {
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

function isLang(value: unknown): value is Lang {
  return (LANGS as readonly unknown[]).includes(value);
}

function apply(value: Lang): void {
  if (typeof document !== 'undefined') document.documentElement.lang = value;
}
