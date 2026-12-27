import { Component, effect, inject, resource, signal } from '@angular/core';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';

import { AuthService } from '../auth/auth.service';
import { brand } from '../brand/brand';
import { suggestLang, t } from '../i18n/i18n';
import { translated } from '../i18n/translated';
import { ThemeService } from '../theme/theme.service';
import { InvitationService } from './invitation.service';

/**
 * Where an invitation's link leads (`/invitation#<token>`): who invites, the free session, and the way to an account.
 * In the e-mail's language, unless the visitor chose another here. The link is then kept in the browser, and out of the
 * address.
 */
@Component({
  selector: 'pta-invitation-page',
  imports: [RouterLink],
  templateUrl: './invitation-page.html',
  styleUrl: '../home/home-page.scss',
})
export class InvitationPage {
  private readonly service = inject(InvitationService);
  private readonly auth = inject(AuthService);
  private readonly router = inject(Router);
  private readonly route = inject(ActivatedRoute);
  protected readonly themes = inject(ThemeService);
  protected readonly t = t;
  protected readonly brand = brand;
  protected readonly translated = translated;
  protected readonly me = this.auth.me;
  protected readonly loaded = this.auth.loaded;

  private readonly token = signal(this.route.snapshot.fragment || this.service.token());
  protected readonly offer = resource({
    params: () => ({ token: this.token() }),
    loader: ({ params }) => (params.token ? this.service.lookUp(params.token) : Promise.resolve({ state: 'UNKNOWN' as const, inviter: null, sessions: [] })),
  });

  constructor() {
    effect(() => {
      if (this.offer.hasValue()) suggestLang(this.offer.value().language);
    });
    effect(() => {
      const token = this.token();
      if (!this.loaded() || !this.offer.hasValue() || !token) return;
      if (this.offer.value().state === 'SENT' && !this.me().linked) {
        this.service.keep(token);
        if (this.route.snapshot.fragment) void this.router.navigate([], { relativeTo: this.route, replaceUrl: true });
      } else if (this.service.token() === token) {
        this.service.forget();
      }
    });
  }
}
