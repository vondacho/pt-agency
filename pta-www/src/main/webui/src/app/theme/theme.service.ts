import { DOCUMENT } from '@angular/common';
import { Injectable, computed, inject, signal } from '@angular/core';

import { lang } from '../i18n/i18n';

/** Daylight or night. */
export type Theme = 'light' | 'dark';

const KEY = 'pta-theme';

/**
 * The display mode: the participant's system preference until they choose one, which is then kept in the browser
 * (localStorage) and set on <html> as data-theme. index.html applies it before the first paint.
 */
@Injectable({ providedIn: 'root' })
export class ThemeService {
  private readonly document = inject(DOCUMENT);
  private readonly media = this.document.defaultView?.matchMedia?.('(prefers-color-scheme: dark)');

  /** The participant's choice, null while they follow their system. */
  readonly chosen = signal<Theme | null>(this.read());
  private readonly system = signal<Theme>(this.media?.matches ? 'dark' : 'light');

  /** The mode in effect. */
  readonly theme = computed<Theme>(() => this.chosen() ?? this.system());

  /** The sign-in address, telling the sign-in pages (another origin) the mode and the language in effect. */
  readonly signInUrl = computed(() => `/login?pta_mode=${this.theme()}&ui_locales=${lang()}`);

  constructor() {
    this.media?.addEventListener?.('change', event => this.system.set(event.matches ? 'dark' : 'light'));
    this.apply(this.chosen());
  }

  /** Switches to the other mode, and keeps it. */
  toggle(): void {
    this.choose(this.theme() === 'dark' ? 'light' : 'dark');
  }

  choose(theme: Theme | null): void {
    this.chosen.set(theme);
    try {
      if (theme) localStorage.setItem(KEY, theme);
      else localStorage.removeItem(KEY);
    } catch {
      // storage unavailable (private mode): the choice lasts for this page only
    }
    this.apply(theme);
  }

  private apply(theme: Theme | null): void {
    const root = this.document.documentElement;
    if (theme) root.dataset['theme'] = theme;
    else delete root.dataset['theme'];
  }

  private read(): Theme | null {
    try {
      const value = localStorage.getItem(KEY);
      return value === 'light' || value === 'dark' ? value : null;
    } catch {
      return null;
    }
  }
}
