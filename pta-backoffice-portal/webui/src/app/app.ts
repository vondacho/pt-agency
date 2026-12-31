import { Component, effect, inject, signal } from '@angular/core';
import { RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';

import { AuthService } from './auth/auth.service';
import { configure, t } from './i18n/i18n';
import { RequestsService } from './requests/requests.service';
import { HeaderSwitches } from '@pta/webui-kit/header-switches';

/**
 * The back office's canvas: a header with the staff menu (and the number of desk requests waiting), the staff
 * member's name, sign-out and the daylight/night switch; the content; a footer. Someone signed in without the staff
 * role is told they have no access.
 */
@Component({
  imports: [HeaderSwitches, RouterLink, RouterLinkActive, RouterOutlet],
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
  protected readonly requests = inject(RequestsService);
  protected readonly year = new Date().getFullYear();
  protected readonly t = t;

  constructor() {
    // the business's languages, once known (the page titles follow: I18nTitleStrategy)
    effect(() => {
      const me = this.auth.me();
      if (me) configure(me.languages, me.defaultLanguage);
    });
  }
}
