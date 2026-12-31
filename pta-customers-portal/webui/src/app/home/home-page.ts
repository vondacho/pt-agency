import { Component, computed, inject, input, signal } from '@angular/core';
import { RouterLink } from '@angular/router';

import { ClosedAccount } from '../account/closed-account';
import { AuthService } from '../auth/auth.service';
import { t, tp } from '../i18n/i18n';
import { titleOf, translated } from '../i18n/translated';
import { GiftNotice } from '../gift/gift-notice';
import { MyGifts } from '../gift/my-gifts';
import { InvitationNotice } from '../invitation/invitation-notice';
import { InvitePanel } from '../invitation/invite-panel';
import { MySubscriptions, shortDate } from '../me/my-space.model';
import { MyBookings, MyProfile, MySubscriptionsService } from '../me/my-space.service';
import { problemDetail } from '../sessions/booking-actions.service';
import { longDay, nowMinutes } from '@pta/webui-kit/calendar';
import { today } from '@pta/webui-kit/dates';
import { hasStarted } from '@pta/webui-kit/schedule';
import { SessionActions } from '../sessions/session-actions';
import { MyRewards } from '../reward/my-rewards';
import { Session, shortTime } from '../sessions/session.model';
import { ThemeService } from '@pta/webui-kit/theme';
import { amount, MyPayments, opensOnline, toCollect } from '../shop/payment.service';

/** How many coming bookings the home space lists. */
const NEXT_BOOKINGS = 5;

/**
 * The participant's home space: next bookings, subscriptions and profile. Visitors get a welcome.
 */
@Component({
  selector: 'pta-home-page',
  imports: [ClosedAccount, GiftNotice, InvitationNotice, InvitePanel, MyGifts, MyRewards, RouterLink, SessionActions],
  templateUrl: './home-page.html',
  styleUrl: './home-page.scss',
})
export class HomePage {
  /** `unpaid` when back from the payment page of a gift left without paying. */
  readonly gift = input<string>();
  /** `choose` when come from the e-mail of a free session to choose. */
  readonly reward = input<string>();

  /** For the sign-in links: they tell the sign-in pages the daylight/night mode. */
  protected readonly themes = inject(ThemeService);
  private readonly auth = inject(AuthService);
  private readonly mySubscriptions = inject(MySubscriptionsService);
  protected readonly space = {
    bookings: inject(MyBookings).bookings,
    subscriptions: this.mySubscriptions.subscriptions,
    profile: inject(MyProfile).profile,
  };

  protected readonly t = t;
  protected readonly titleOf = titleOf;
  protected readonly translated = translated;
  protected readonly tp = tp;
  private readonly payments = inject(MyPayments).payments;
  /** Online payments: every product still to collect, then the latest, five in all or more. */
  protected readonly paid = computed(() => {
    const all = this.payments.hasValue() ? this.payments.value() : [];
    const waiting = all.filter(toCollect);
    return [...waiting, ...all.filter(p => !toCollect(p))].slice(0, Math.max(5, waiting.length));
  });
  protected readonly toCollect = toCollect;
  protected readonly opensOnline = opensOnline;
  protected readonly amount = amount;

  protected readonly me = this.auth.me;
  protected readonly loaded = this.auth.loaded;

  protected readonly nextBookings = computed(() =>
    (this.space.bookings.hasValue() ? this.space.bookings.value() : []).slice(0, NEXT_BOOKINGS));
  protected readonly moreBookings = computed(() =>
    Math.max(0, (this.space.bookings.hasValue() ? this.space.bookings.value().length : 0) - NEXT_BOOKINGS));
  protected readonly mine = computed<MySubscriptions>(() =>
    this.space.subscriptions.hasValue() ? this.space.subscriptions.value() : { subscriptions: [], requests: [] });
  protected readonly profile = computed(() => (this.space.profile.hasValue() ? this.space.profile.value() : undefined));

  protected readonly cancelling = signal<string | null>(null);
  protected readonly requestError = signal<string | null>(null);

  private readonly today = today();

  protected when(session: Session): string {
    return `${longDay(session.day)}, ${shortTime(session.start)}–${shortTime(session.stop)}`;
  }

  protected started(session: Session): boolean {
    return hasStarted(session, this.today, nowMinutes());
  }

  protected shortDate = shortDate;

  protected planningLink(session: Session) {
    return { view: 'day', date: session.day, focus: session.id, session: session.id };
  }

  protected async cancelRequest(id: string) {
    this.cancelling.set(id);
    this.requestError.set(null);
    try {
      await this.mySubscriptions.cancelRequest(id);
    } catch (e) {
      this.requestError.set(problemDetail(e));
    } finally {
      this.cancelling.set(null);
    }
  }
}
