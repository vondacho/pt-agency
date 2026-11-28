import { Component, computed, inject } from '@angular/core';
import { RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';

import { AuthService } from './auth/auth.service';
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

  /** "Alice Martin" → "AM", "alice" → "A" */
  protected readonly initials = computed(() =>
    (this.auth.me().name ?? '')
      .split(/\s+/)
      .filter(Boolean)
      .slice(0, 2)
      .map(part => part[0].toUpperCase())
      .join(''));
}
