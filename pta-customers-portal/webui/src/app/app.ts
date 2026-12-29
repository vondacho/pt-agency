import { Component, computed, DestroyRef, effect, inject, signal } from '@angular/core';
import { RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';

import { AuthService } from './auth/auth.service';
import { brand, initials } from './brand/brand';
import { LANG_NAMES, lang, languages, multilingual, setLang, t } from './i18n/i18n';
import { ThemeService } from './theme/theme.service';
import { LanguageTold } from './i18n/language-told';
import { VenueService } from './venues/venue.service';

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
  private readonly venues = inject(VenueService).venues;
  /** The venues have their page once the business has one. */
  protected readonly hasVenues = computed(() => this.venues.hasValue() && this.venues.value().length > 0);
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

  /** The header's pictures; with several, the one shown changes every few seconds (not for reduced motion). */
  protected readonly banners = computed(() => brand().banners?.length ? brand().banners! : brand().banner ? [{ url: brand().banner! }] : []);
  protected readonly shown = signal(0);
  /** The whole picture shown (the header takes its proportions): the pictures stop changing meanwhile. */
  protected readonly expanded = signal(false);
  /** The picture shown's width / height, when known: it can then be shown whole. */
  protected readonly aspect = computed(() => {
    const b = this.banners()[this.shown()] as { width?: number; height?: number } | undefined;
    return b?.width && b?.height ? `${b.width} / ${b.height}` : null;
  });
  /** The last picture loaded: the next one loads while the current one shows. */
  protected readonly ready = signal(1);

  constructor() {
    inject(LanguageTold);
    const reducedMotion = typeof matchMedia === 'function' && matchMedia('(prefers-reduced-motion: reduce)').matches;
    let timer: ReturnType<typeof setInterval> | undefined;
    effect(() => {
      clearInterval(timer);
      const count = this.banners().length;
      this.shown.set(0);
      this.ready.set(Math.min(1, count - 1));
      if (count < 2 || reducedMotion) return;
      timer = setInterval(() => {
        if ((typeof document !== 'undefined' && document.hidden) || this.expanded()) return;
        const next = (this.shown() + 1) % count;
        this.shown.set(next);
        this.ready.update(r => Math.max(r, Math.min(next + 1, count - 1)));
      }, (brand().bannerSeconds ?? 6) * 1000);
    });
    inject(DestroyRef).onDestroy(() => clearInterval(timer));
  }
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
