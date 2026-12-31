import { locale } from './i18n/i18n';

export { problemDetail, ptaRequestHeader } from '@pta/webui-kit/api';
export { addDays as plusDays, day, isoDate, moment, startOfWeek as mondayOf, time, today } from '@pta/webui-kit/dates';

/** 1200 in CHF → CHF 1,200.00, in the language's way */
export function money(amount: number | null | undefined, currency: string): string {
  if (amount == null) return '';
  return new Intl.NumberFormat(locale(), { style: 'currency', currency: currency.toUpperCase() }).format(amount);
}
