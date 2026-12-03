import { Component, effect, inject } from '@angular/core';
import { RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';

import { AuthService } from './auth/auth.service';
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
})
export class App {
  protected readonly auth = inject(AuthService);
  protected readonly themes = inject(ThemeService);
  protected readonly year = new Date().getFullYear();

  constructor() {
    // the tab's title names the business
    effect(() => (document.title = `Coach workspace · ${this.auth.business()}`));
  }
}
