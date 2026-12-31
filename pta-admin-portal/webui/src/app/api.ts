import { locale } from './i18n/i18n';

export { problemDetail, ptaRequestHeader } from '@pta/webui-kit/api';
export { today } from '@pta/webui-kit/dates';

/** An amount in a currency's minor unit (centimes), e.g. 15000 chf → CHF 150.00 */
export function money(minor: number | null | undefined, currency: string | null | undefined): string {
  if (minor == null || !currency) return '';
  return new Intl.NumberFormat(locale(), { style: 'currency', currency: currency.toUpperCase() }).format(minor / 100);
}
