import { Component, inject, input } from '@angular/core';

import { LANG_NAMES, lang, languages, multilingual, say, setLang } from './i18n';
import { ThemeService } from './theme';

/**
 * The header's switches: daylight or night, which shows the mode it switches to, then the site's languages, each one
 * named in itself (absent when there is only one). White, for a dark header or a picture. Says the portal's
 * `common.toDaylight`, `toNight`, `daylight`, `night` and `language`, or those of the part given as `words`.
 *
 * Pushed to the header's end; `--switches-start: 0` keeps them where they are.
 */
@Component({
  selector: 'pta-header-switches',
  template: `
    @let dark = themes.theme() === 'dark';
    <button type="button" class="theme" (click)="themes.toggle()"
            [attr.aria-label]="word(dark ? 'toDaylight' : 'toNight')" [attr.title]="word(dark ? 'daylight' : 'night')">
      @if (dark) {
        <svg viewBox="0 0 24 24" aria-hidden="true" class="icon-sun">
          <circle cx="12" cy="12" r="4.5" />
          <path d="M12 2v2.5M12 19.5V22M2 12h2.5M19.5 12H22M4.9 4.9l1.8 1.8M17.3 17.3l1.8 1.8M4.9 19.1l1.8-1.8M17.3 6.7l1.8-1.8" />
        </svg>
      } @else {
        <svg viewBox="0 0 24 24" aria-hidden="true" class="icon-moon">
          <path d="M20.5 14.5A8.5 8.5 0 0 1 9.5 3.5a8.5 8.5 0 1 0 11 11Z" />
        </svg>
      }
    </button>
    @if (multilingual()) {
      <div class="langs" role="group" [attr.aria-label]="word('language')">
        @for (l of languages(); track l) {
          <button type="button" class="lang" [attr.lang]="l" [attr.aria-pressed]="lang() === l"
                  [attr.aria-label]="names[l]" [attr.title]="names[l]" (click)="setLang(l)">{{ l.toUpperCase() }}</button>
        }
      </div>
    }
  `,
  styles: `
    /* in the header's own line, as if they were written there */
    :host { display: contents; }
    .theme {
      display: grid; flex-shrink: 0; place-items: center; width: 2.1rem; height: 2.1rem; margin-left: var(--switches-start, auto);
      padding: 0; border: 1px solid rgb(255 255 255 / 0.45); border-radius: 999px; background: rgb(255 255 255 / 0.12);
      color: #ffffff; cursor: pointer;
    }
    .theme:hover { background: rgb(255 255 255 / 0.22); }
    :is(.theme, .lang):focus-visible { outline: 2px solid #ffffff; outline-offset: 2px; }
    svg {
      width: 1.1rem; height: 1.1rem; fill: none; stroke: currentColor; stroke-width: 1.8; stroke-linecap: round;
      stroke-linejoin: round;
    }
    .icon-moon { fill: currentColor; stroke: none; }
    .langs {
      display: inline-flex; flex-shrink: 0; padding: 0.15rem; border: 1px solid rgb(255 255 255 / 0.45); border-radius: 999px;
      background: rgb(255 255 255 / 0.12);
    }
    .lang {
      min-width: 2.1rem; padding: 0.25rem 0.45rem; border: 0; border-radius: 999px; background: transparent;
      color: rgb(255 255 255 / 0.85); font: inherit; font-size: 0.75rem; font-weight: 650; letter-spacing: 0.04em; cursor: pointer;
    }
    .lang:hover { background: rgb(255 255 255 / 0.15); color: #ffffff; }
    .lang[aria-pressed='true'] { background: #ffffff; color: var(--header-bg, #1d2350); }
  `,
})
export class HeaderSwitches {
  /** the part of the portal's dictionary with their words */
  readonly words = input('common');
  protected readonly themes = inject(ThemeService);
  protected readonly lang = lang;
  protected readonly languages = languages;
  protected readonly multilingual = multilingual;
  protected readonly names = LANG_NAMES;
  protected readonly setLang = setLang;

  protected word(key: string): string {
    return say(`${this.words()}.${key}`);
  }
}
