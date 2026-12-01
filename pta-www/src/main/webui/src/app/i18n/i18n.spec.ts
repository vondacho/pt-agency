import { monthLabel } from '../sessions/calendar';
import { availabilityLabel } from '../sessions/session.model';
import { en } from './en';
import { es } from './es';
import { fr } from './fr';
import { pt } from './pt';
import { lang, LANGS, locale, setLang, t, tp } from './i18n';

/** Every message path of a dictionary, e.g. `home.title`. */
function paths(messages: object, prefix = ''): string[] {
  return Object.entries(messages).flatMap(([key, value]) =>
    typeof value === 'string' ? [`${prefix}${key}`] : paths(value as object, `${prefix}${key}.`));
}

describe('i18n', () => {
  afterEach(() => {
    setLang('en');
    localStorage.removeItem('pta-lang');
  });

  it('speaks French, English, Spanish and Portuguese, with every message in each', () => {
    expect(LANGS).toEqual(['fr', 'en', 'es', 'pt']);
    const keys = paths(en);
    for (const dictionary of [fr, es, pt]) {
      expect(paths(dictionary)).toEqual(keys);
      expect(paths(dictionary).filter(k => !t(k as never).trim())).toEqual([]);
    }
  });

  it('replaces the placeholders', () => {
    expect(t('home.welcome', { name: 'Alice' })).toBe('Welcome, Alice');
    setLang('fr');
    expect(t('home.welcome', { name: 'Alice' })).toBe('Bienvenue, Alice');
  });

  it('follows each language\'s plural rules', () => {
    expect(tp('shop.sessions', 0)).toBe('0 sessions');
    expect(tp('shop.sessions', 1)).toBe('1 session');
    setLang('fr');
    expect(tp('shop.sessions', 0)).toBe('0 séance');
    expect(tp('shop.sessions', 10)).toBe('10 séances');
    setLang('es');
    expect(tp('booking.seatsLeft', 1)).toBe('Queda 1 plaza');
    setLang('pt');
    expect(tp('booking.seatsLeft', 3)).toBe('Restam 3 lugares');
  });

  it('keeps the choice, tells it to the page, and formats dates in the language', () => {
    setLang('es');
    expect(lang()).toBe('es');
    expect(localStorage.getItem('pta-lang')).toBe('es');
    expect(document.documentElement.lang).toBe('es');
    expect(locale()).toBe('es-ES');
    expect(monthLabel('2026-11-01')).toBe('noviembre de 2026');
    setLang('fr');
    expect(monthLabel('2026-11-01')).toBe('novembre 2026');
    expect(availabilityLabel({ kind: 'full', waitlisted: 2 })).toBe("Complet · 2 en liste d'attente");
    setLang('pt');
    expect(locale()).toBe('pt-PT');
    expect(monthLabel('2026-11-01')).toBe('novembro de 2026');
  });
});
