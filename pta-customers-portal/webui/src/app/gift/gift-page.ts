import { Component, effect, inject, resource, signal } from '@angular/core';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';

import { AuthService } from '../auth/auth.service';
import { brand } from '../brand/brand';
import { locale, suggestLang, t } from '../i18n/i18n';
import { translated } from '../i18n/translated';
import { MySubscriptionsService } from '../me/my-space.service';
import { problemDetail } from '../sessions/booking-actions.service';
import { ThemeService } from '../theme/theme.service';
import { GiftOffer, GiftService, terms } from './gift.service';

/**
 * Where a gift's link leads (`/gift#<token>`): who offers what, and the way to have it: at once for a participant, by
 * signing in or creating an account for anyone else. In the e-mail's language, unless the visitor chose another here.
 * The link is kept in the browser meanwhile, and out of the address.
 */
@Component({
  selector: 'pta-gift-page',
  imports: [RouterLink],
  templateUrl: './gift-page.html',
  styleUrl: './gift-page.scss',
})
export class GiftPage {
  private readonly service = inject(GiftService);
  private readonly auth = inject(AuthService);
  private readonly subscriptions = inject(MySubscriptionsService);
  private readonly router = inject(Router);
  private readonly route = inject(ActivatedRoute);
  protected readonly themes = inject(ThemeService);
  protected readonly t = t;
  protected readonly brand = brand;
  protected readonly translated = translated;
  protected readonly terms = terms;
  protected readonly me = this.auth.me;
  protected readonly loaded = this.auth.loaded;
  protected readonly busy = signal(false);
  protected readonly error = signal('');

  private readonly token = signal(this.route.snapshot.fragment || this.service.token());
  protected readonly offer = resource({
    params: () => ({ token: this.token() }),
    loader: ({ params }) => (params.token ? this.service.lookUp(params.token) : Promise.resolve<GiftOffer>({ state: 'UNKNOWN' })),
  });

  constructor() {
    effect(() => {
      if (this.offer.hasValue()) suggestLang(this.offer.value().language);
    });
    effect(() => {
      const token = this.token();
      if (!this.offer.hasValue() || !token) return;
      if (this.offer.value().state === 'SENT') {
        this.service.keep(token);
        if (this.route.snapshot.fragment) void this.router.navigate([], { relativeTo: this.route, replaceUrl: true });
      } else if (this.service.token() === token) {
        this.service.forget();
      }
    });
  }

  protected day(instant: string): string {
    return new Intl.DateTimeFormat(locale(), { dateStyle: 'long' }).format(new Date(instant));
  }

  /** Theirs at once; their space then says so. */
  protected async take() {
    this.busy.set(true);
    this.error.set('');
    try {
      const outcome = await this.service.take(this.token() ?? undefined);
      if (outcome === 'GIVEN') {
        this.subscriptions.subscriptions.reload();
        await this.router.navigateByUrl('/');
      } else {
        this.error.set(t(outcome === 'FAILED' ? 'gift.failed' : 'gift.refused'));
      }
    } catch (e) {
      this.error.set(problemDetail(e));
    } finally {
      this.busy.set(false);
    }
  }
}
