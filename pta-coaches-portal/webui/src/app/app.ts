import { Component, effect, inject, signal } from '@angular/core';
import { RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';

import { AuthService } from './auth/auth.service';
import { configure, lang, LANG_NAMES, languages, multilingual, setLang, t } from './i18n/i18n';
import { ThemeService } from './theme/theme.service';

/**
 * The coach workspace's canvas: a header with the coach's menu, their name, sign-out and the daylight/night switch;
 * the content; a footer. Someone signed in who is not a coach of this business is told so.
 */
@Component({
  imports: [RouterLink, RouterLinkActive, RouterOutlet],
  selector: 'app-root',
  styleUrl: './app.scss',
  templateUrl: './app.html',
  host: { '(document:keydown.escape)': 'menuOpen.set(false)' },
})
export class App {
  /** the business's logo, until it cannot be shown: then its initials */
  protected readonly logo = signal(true);
  /** on a phone or tablet: the menu and the controls, folded under the menu button, shown */
  protected readonly menuOpen = signal(false);
  protected readonly auth = inject(AuthService);
  protected readonly themes = inject(ThemeService);
  protected readonly year = new Date().getFullYear();
  protected readonly t = t;
  protected readonly lang = lang;
  protected readonly langs = languages;
  protected readonly langNames = LANG_NAMES;
  protected readonly multilingual = multilingual;
  protected readonly setLang = setLang;

  constructor() {
    // the business's languages, once known
    effect(() => {
      const me = this.auth.me();
      if (me) configure(me.languages, me.defaultLanguage);
    });
    // the tab's title names the business, in the language
    effect(() => (document.title = t('app.title', { business: this.auth.business() })));
  }
}
