import { Component, computed, inject, signal } from '@angular/core';
import { Router, RouterLink } from '@angular/router';

import { AuthService } from '../auth/auth.service';
import { t, tp } from '../i18n/i18n';
import { titleOf, translated } from '../i18n/translated';
import { shortDate } from '../me/my-space.model';
import { problemDetail } from '../sessions/booking-actions.service';
import { longDay } from '@pta/webui-kit/calendar';
import { shortTime } from '../sessions/session.model';
import { ThemeService } from '@pta/webui-kit/theme';
import { Closure, ClosureService } from './closure.service';
import { MyData } from './my-data';

/** The client reads what closing their account changes, then closes it, or not. */
@Component({
  selector: 'pta-close-account-page',
  imports: [MyData, RouterLink],
  providers: [ClosureService],
  templateUrl: './close-account-page.html',
  styleUrl: './account.scss',
})
export class CloseAccountPage {
  private readonly service = inject(ClosureService);
  private readonly router = inject(Router);
  private readonly auth = inject(AuthService);
  /** For the sign-in link: it tells the sign-in pages the daylight/night mode. */
  protected readonly themes = inject(ThemeService);
  protected readonly t = t;
  protected readonly tp = tp;
  protected readonly titleOf = titleOf;
  protected readonly translated = translated;
  protected readonly shortDate = shortDate;
  protected readonly me = this.auth.me;
  protected readonly loaded = this.auth.loaded;
  protected readonly resource = this.service.closure;
  protected readonly closure = computed<Closure | undefined>(() => (this.resource.hasValue() ? this.resource.value() : undefined));
  protected readonly closing = signal(false);
  protected readonly error = signal<string | null>(null);

  protected when(session: { start: string; stop: string }): string {
    return `${longDay(session.start.slice(0, 10))}, ${shortTime(session.start.slice(11))}–${shortTime(session.stop.slice(11))}`;
  }

  protected async close() {
    this.closing.set(true);
    this.error.set(null);
    try {
      await this.service.close();
      await this.router.navigateByUrl('/');
    } catch (e) {
      this.error.set(problemDetail(e));
      this.closing.set(false);
    }
  }
}
