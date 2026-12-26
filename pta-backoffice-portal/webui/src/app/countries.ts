import { locale } from './i18n/i18n';

/** Where businesses are, as offered in forms (ISO codes). */
export const COUNTRIES = ['CH', 'PT', 'FR', 'DE', 'AT', 'IT', 'ES', 'BE', 'LU'];

/** The country's name in the language, e.g. CH → Suisse in French. */
export function countryName(code: string): string {
  return new Intl.DisplayNames([locale()], { type: 'region' }).of(code) ?? code;
}
