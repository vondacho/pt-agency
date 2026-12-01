import { Component, computed, inject } from '@angular/core';
import { RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';

import { AuthService } from './auth/auth.service';
import { brand, initials } from './brand/brand';
import { LANG_NAMES, lang, languages, multilingual, setLang, t } from './i18n/i18n';
import { ThemeService } from './theme/theme.service';

/**
 * The page canvas: a header with the fitness banner, the navigation and the signed-in participant's name (leading to
 * their space), the content (sessions, shop or the participant's space), and a footer.
 */
@Component({
  imports: [RouterLink, RouterLinkActive, RouterOutlet],
  selector: 'app-root',
  styleUrl: './app.scss',
  templateUrl: './app.html',
})
export class App {
  protected readonly auth = inject(AuthService);
  /** Daylight or night mode, switched from the header. */
  protected readonly themes = inject(ThemeService);
  protected readonly year = new Date().getFullYear();
  protected readonly t = t;
  /** French, English or Spanish, switched from the header. */
  protected readonly langs = languages;
  protected readonly multilingual = multilingual;
  /** This instance's name, logo, texts and links. */
  protected readonly brand = brand;
  protected readonly brandInitials = computed(() => initials(brand().name));
  /** The instance's own tagline in the current language, else the site's. */
  protected readonly tagline = computed(() => brand().tagline?.[lang()] ?? t('header.tagline'));
  protected readonly subline = computed(() => brand().subline?.[lang()] ?? t('header.subline'));
  protected readonly langNames = LANG_NAMES;
  protected readonly lang = lang;
  protected readonly setLang = setLang;

  /** "Alice Martin" → "AM", "alice" → "A" */
  protected readonly initials = computed(() =>
    (this.auth.me().name ?? '')
      .split(/\s+/)
      .filter(Boolean)
      .slice(0, 2)
      .map(part => part[0].toUpperCase())
      .join(''));
}
