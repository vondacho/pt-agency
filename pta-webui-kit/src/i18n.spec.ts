import { configure, defaultLanguage, isLang, lang, languages, LANGS, locale, multilingual, say, setLang, speaksOf, suggestLang } from './i18n';
import { speech, t, tp } from './words.fixture';

describe('i18n', () => {
  afterEach(() => {
    speech.own = {};
    localStorage.removeItem('pta-lang');
    configure(LANGS, 'en');
  });

  it('says a message in the current language, its placeholders replaced', () => {
    expect(t('hello', { name: 'Alice' })).toBe('Hello, Alice');
    setLang('fr');
    expect(t('hello', { name: 'Alice' })).toBe('Bonjour, Alice');
    // one whose value is not given stays as written
    expect(t('hello')).toBe('Bonjour, {name}');
  });

  it('names in every message what the portal says', () => {
    expect(t('brand')).toBe('Train with Operhythm');
    expect(t('brand', { brand: 'Lucia' })).toBe('Train with Lucia');
  });

  it('follows each language\'s plural rules', () => {
    expect([0, 1, 2].map((n) => tp('seats', n))).toEqual(['0 seats left', '1 seat left', '2 seats left']);
    setLang('fr');
    expect([0, 1, 2].map((n) => tp('seats', n))).toEqual(['0 place restante', '1 place restante', '2 places restantes']);
  });

  it('says what the business words otherwise, the portal\'s words elsewhere', () => {
    speech.own = { fr: { hello: 'Salut {name}', seats: { other: 'Encore {n}' } } };
    expect(t('hello', { name: 'Bob' })).toBe('Hello, Bob');
    setLang('fr');
    expect(t('hello', { name: 'Bob' })).toBe('Salut Bob');
    expect(tp('seats', 1)).toBe('1 place restante');
    expect(tp('seats', 3)).toBe('Encore 3');
  });

  it('knows the portal\'s messages by their keys, and gives the key of one it has not', () => {
    expect(speaksOf('refusals.SoldOut')).toBe(true);
    expect(speaksOf('refusals')).toBe(false);
    expect(speaksOf('refusals.constructor')).toBe(false);
    expect(say('refusals.Unheard')).toBe('refusals.Unheard');
  });

  it('keeps the language chosen, tells it to the page, and formats in it', () => {
    setLang('pt');
    expect([lang(), locale(), document.documentElement.lang, localStorage.getItem('pta-lang')]).toEqual(['pt', 'pt-PT', 'pt', 'pt']);
  });

  it('offers only the business\'s languages, its default one when the browser speaks none of them', () => {
    // the test browser speaks English
    configure(['pt', 'fr', 'xx'], 'pt');
    expect([languages(), lang(), defaultLanguage(), multilingual()]).toEqual([['pt', 'fr'], 'pt', 'pt', true]);
    localStorage.setItem('pta-lang', 'es');
    configure(['fr'], 'es');
    expect([lang(), defaultLanguage(), multilingual()]).toEqual(['fr', 'fr', false]);
    configure(null, undefined);
    expect([languages(), lang()]).toEqual([LANGS, 'es']);
  });

  it('takes the language suggested, unless one was chosen or it is not offered', () => {
    configure(['en', 'fr'], 'en');
    suggestLang('de');
    suggestLang(undefined);
    expect(lang()).toBe('en');
    suggestLang('fr');
    expect(lang()).toBe('fr');
    suggestLang('en');
    expect(lang()).toBe('fr');
  });

  it('knows a language from anything else', () => {
    expect(['fr', 'xx', null].map(isLang)).toEqual([true, false, false]);
  });
});
