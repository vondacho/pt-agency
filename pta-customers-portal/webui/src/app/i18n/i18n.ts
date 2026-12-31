import { signal } from '@angular/core';
import * as kit from '@pta/webui-kit/i18n';

import { brand } from '../brand/brand';
import { de } from './de';
import { en } from './en';
import { es } from './es';
import { fr } from './fr';
import { pt } from './pt';

/**
 * What the site says, in its five dictionaries; the languages themselves are pta-webui-kit's. Messages may name the
 * brand: `{brand}` is replaced by the instance's name.
 */
export { configure, type Lang, lang, LANG_NAMES, languages, LANGS, locale, multilingual, setLang, suggestLang } from '@pta/webui-kit/i18n';

/** The same keys as the English messages, each language's own words. */
export type Messages = kit.Messages<typeof en>;
export type Key = kit.Key<typeof en>;
export type PluralKey = kit.PluralKey<typeof en>;

/** The instance's own wording, per language, over the site's (see {@link override}). */
const overrides = signal<Partial<Record<kit.Lang, object>>>({});

export const { t, tp } = kit.speaks(en, { fr, es, pt, de }, { own: overrides, values: () => ({ brand: brand().name }) });

/**
 * The instance's own wording: per language, any messages of the dictionaries said otherwise (same nesting, e.g.
 * `{"fr": {"home": {"title": "Danser avec Lucia"}}}`). Placeholders such as `{brand}` or `{n}` work the same.
 */
export function override(messages: Partial<Record<string, object>>): void {
  const valid: Partial<Record<kit.Lang, object>> = {};
  for (const [key, value] of Object.entries(messages)) {
    if (kit.isLang(key) && value && typeof value === 'object') valid[key] = value;
  }
  overrides.set(valid);
}
