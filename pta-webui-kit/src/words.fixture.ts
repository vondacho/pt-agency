import { type Lang, type Messages, speaks } from './i18n';

/** A small portal's dictionary, for the tests: what the shared pieces say, and a few messages of its own. */
export const en = {
  hello: 'Hello, {name}',
  brand: 'Train with {brand}',
  seats: { one: '{n} seat left', other: '{n} seats left' },
  common: { toDaylight: 'Switch to daylight mode', toNight: 'Switch to night mode', daylight: 'Daylight mode', night: 'Night mode', language: 'Language' },
  header: { language: 'The language of the site' },
  calendar: { today: 'Today', tomorrow: 'Tomorrow' },
  map: { label: 'Map', failed: 'The map cannot be shown at the moment.', show: 'Show the map', hide: 'Hide the map' },
  errors: { expired: 'Sign in again.', forbidden: 'Not allowed.', generic: 'Something went wrong.' },
  refusals: { SoldOut: 'Sold out.', TooMany: 'No more than {max}.' },
};
export const fr: Messages<typeof en> = {
  ...en, hello: 'Bonjour, {name}', seats: { one: '{n} place restante', other: '{n} places restantes' },
  common: { ...en.common, language: 'Langue' },
};

export const speech: { own: Partial<Record<Lang, object>> } = { own: {} };
export const { t, tp } = speaks(en, { fr, es: en, pt: en, de: { ...en, hello: '' } }, { own: () => speech.own, values: () => ({ brand: 'Operhythm' }) });
