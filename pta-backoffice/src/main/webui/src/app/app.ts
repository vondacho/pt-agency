import { Component, effect, inject } from '@angular/core';
import { RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';

import { AuthService } from './auth/auth.service';
import { RequestsService } from './requests/requests.service';
import { ThemeService } from './theme/theme.service';

/**
 * The back office's canvas: a header with the staff menu (and the number of desk requests waiting), the staff
 * member's name, sign-out and the daylight/night switch; the content; a footer. Someone signed in without the staff
 * role is told they have no access.
 */
@Component({
  imports: [RouterLink, RouterLinkActive, RouterOutlet],
  selector: 'app-root',
  styleUrl: './app.scss',
  templateUrl: './app.html',
})
export class App {
  protected readonly auth = inject(AuthService);
  protected readonly requests = inject(RequestsService);
  protected readonly themes = inject(ThemeService);
  protected readonly year = new Date().getFullYear();

  constructor() {
    // the tab's title names the business
    effect(() => (document.title = `Back office · ${this.auth.business()}`));
  }
}
