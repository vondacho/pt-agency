import { TestBed } from '@angular/core/testing';

import { HeaderSwitches } from './header-switches';
import { configure, setLang } from './i18n';
import './words.fixture';

describe('HeaderSwitches', () => {
  beforeEach(() => {
    localStorage.clear();
    delete document.documentElement.dataset['theme'];
    configure(['en', 'fr'], 'en');
    setLang('en');
  });

  async function open(words?: string) {
    const fixture = TestBed.createComponent(HeaderSwitches);
    if (words) fixture.componentRef.setInput('words', words);
    await fixture.whenStable();
    return { fixture, page: fixture.nativeElement as HTMLElement };
  }

  it('shows the mode it switches to, and switches', async () => {
    const { fixture, page } = await open();
    const button = page.querySelector<HTMLButtonElement>('.theme')!;
    const labels = ['Switch to daylight mode', 'Switch to night mode'];
    const before = button.getAttribute('aria-label')!;
    expect(labels).toContain(before);
    button.click();
    await fixture.whenStable();
    expect(button.getAttribute('aria-label')).toBe(labels.find(l => l !== before));
    expect(document.documentElement.dataset['theme']).toBe(before === labels[1] ? 'dark' : 'light');
  });

  it('names each language in itself, and changes it', async () => {
    const { fixture, page } = await open();
    const langs = [...page.querySelectorAll<HTMLButtonElement>('.lang')];
    expect(langs.map(b => [b.textContent, b.title, b.getAttribute('aria-pressed')])).toEqual([['EN', 'English', 'true'], ['FR', 'Français', 'false']]);
    langs[1].click();
    await fixture.whenStable();
    expect(langs.map(b => b.getAttribute('aria-pressed'))).toEqual(['false', 'true']);
    expect(page.querySelector('.langs')?.getAttribute('aria-label')).toBe('Langue');
  });

  it('has no languages where there is only one', async () => {
    configure(['en'], 'en');
    expect((await open()).page.querySelector('.langs')).toBeNull();
  });

  it('says the words of the part of the dictionary it is given', async () => {
    expect((await open('header')).page.querySelector('.langs')?.getAttribute('aria-label')).toBe('The language of the site');
  });
});
