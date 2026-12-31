import { Component, effect, inject } from '@angular/core';
import { RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';

import { AuthService } from './auth/auth.service';
import { configure, t } from './i18n/i18n';
import { HeaderSwitches } from '@pta/webui-kit/header-switches';

/**
 * The console's canvas: a header with the operator's menu, their name, sign-out and the daylight/night switch; the
 * content; a footer. Someone signed in who is not the platform's operator is told they have no access.
 */
@Component({
  imports: [HeaderSwitches, RouterLink, RouterLinkActive, RouterOutlet],
  selector: 'app-root',
  styleUrl: './app.scss',
  templateUrl: './app.html',
})
export class App {
  protected readonly auth = inject(AuthService);
  protected readonly year = new Date().getFullYear();
  protected readonly t = t;

  constructor() {
    // the console's languages, once known
    effect(() => {
      const me = this.auth.me();
      if (me) configure(me.languages, me.defaultLanguage);
    });
    effect(() => (document.title = t('app.title')));
  }
}
