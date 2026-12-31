import * as kit from '@pta/webui-kit/i18n';

import { de } from './de';
import { en } from './en';
import { es } from './es';
import { fr } from './fr';
import { pt } from './pt';

/** What this portal says, in its five dictionaries; the languages themselves are pta-webui-kit's. */
export { configure, defaultLanguage, type Lang, lang, LANG_NAMES, languages, LANGS, locale, multilingual, setLang } from '@pta/webui-kit/i18n';

/** The same keys as the English messages, each language's own words. */
export type Messages = kit.Messages<typeof en>;
export type Key = kit.Key<typeof en>;
export type PluralKey = kit.PluralKey<typeof en>;

export const { t, tp } = kit.speaks(en, { fr, es, pt, de });
