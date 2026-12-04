import { Component, inject } from '@angular/core';
import { RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';

import { AuthService } from './auth/auth.service';
import { ThemeService } from './theme/theme.service';

/**
 * The console's canvas: a header with the operator's menu, their name, sign-out and the daylight/night switch; the
 * content; a footer. Someone signed in who is not the platform's operator is told they have no access.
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
}
