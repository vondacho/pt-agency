import { Component, computed, inject, input, signal } from '@angular/core';
import { RouterLink } from '@angular/router';

import { OfferForm } from '../gift/offer-form';
import { AuthService } from '../auth/auth.service';
import { CatalogueItem, offerFor, price, shortDate } from '../me/my-space.model';
import { MySubscriptionsService } from '../me/my-space.service';
import { problemDetail } from '../sessions/booking-actions.service';
import { addDays, today } from '../sessions/calendar';
import { CatalogueService } from './catalogue.service';
import { MAX_DAYS_AHEAD, MyPayments, opensOnline, PaymentService } from './payment.service';
import { ThemeService } from '../theme/theme.service';
import { t, tp } from '../i18n/i18n';
import { translated } from '../i18n/translated';

/**
 * The catalogue of subscriptions and passes. Participants buy one online (Stripe), starting on the day they choose,
 * or request it; the coach then confirms it.
 */
@Component({
  selector: 'pta-shop-page',
  imports: [OfferForm, RouterLink],
  templateUrl: './shop-page.html',
  styleUrl: './shop-page.scss',
})
export class ShopPage {
  protected readonly t = t;
  protected readonly translated = translated;
  protected readonly tp = tp;
  /** For the sign-in links: they tell the sign-in pages the daylight/night mode. */
  protected readonly themes = inject(ThemeService);
  protected readonly catalogue = inject(CatalogueService);
  private readonly auth = inject(AuthService);
  private readonly mySpace = inject(MySubscriptionsService);

  protected readonly me = this.auth.me;

  /** `cancelled` when back from a payment page left without paying. */
  readonly payment = input<string>();

  protected readonly payments = inject(PaymentService);
  /** The item being bought online, its start date, and the earliest and latest start. */
  protected readonly buying = signal<string | null>(null);
  protected readonly today = today();
  protected readonly lastStart = addDays(this.today, MAX_DAYS_AHEAD);
  protected readonly startDate = signal(this.today);
  protected readonly startValid = computed(() => this.startDate() >= this.today && this.startDate() <= this.lastStart);
  protected readonly cancelledDismissed = signal(false);
  private readonly mine = computed(() =>
    this.mySpace.subscriptions.hasValue() ? this.mySpace.subscriptions.value() : { subscriptions: [], requests: [] });

  /** Article being requested or cancelled, and the last error per article. */
  protected readonly pending = signal<string | null>(null);
  protected readonly errors = signal<Record<string, string>>({});

  private readonly myPayments = inject(MyPayments).payments;
  /** The digital products and packs of exercises they bought. */
  private readonly bought = computed(() => new Set((this.myPayments.hasValue() ? this.myPayments.value() : []).filter(opensOnline).map(p => p.articleId)));

  /** Bought online only, theirs once paid; never requested at the desk. */
  protected onlineOnly(item: CatalogueItem): boolean {
    return item.kind !== 'SUBSCRIPTION' && item.kind !== 'PASS';
  }

  protected has(item: CatalogueItem): boolean {
    return this.bought().has(item.id);
  }

  protected offer(item: CatalogueItem) {
    return offerFor(item, this.me(), this.mine());
  }

  /** The subscription or pass being offered to someone. */
  protected readonly offering = signal<string | null>(null);

  /** What a participant can offer to someone, whatever they hold: paid online. */
  protected canOffer(item: CatalogueItem): boolean {
    return this.catalogue.online() && this.me().linked && !this.onlineOnly(item) && !item.trial && !!item.price;
  }

  protected startOffer(item: CatalogueItem) {
    this.buying.set(null);
    this.offering.set(item.id);
  }

  protected price = price;
  protected shortDate = shortDate;

  protected buy(item: CatalogueItem) {
    this.offering.set(null);
    this.startDate.set(this.today);
    this.errors.update(errors => ({ ...errors, [item.id]: '' }));
    this.buying.set(item.id);
  }

  protected setStart(event: Event) {
    this.startDate.set((event.target as HTMLInputElement).value);
  }

  /** Opens the payment: the participant leaves for Stripe's page and comes back to the shop. */
  protected async pay(item: CatalogueItem) {
    if (!this.startValid()) return;
    await this.run(item, () => this.payments.pay(item.id, this.startDate()));
  }

  /** A programme, a pack of exercises or a product: no start to choose, theirs from the day it is paid. */
  protected async payNow(item: CatalogueItem) {
    this.startDate.set(this.today);
    await this.pay(item);
  }

  protected async request(item: CatalogueItem) {
    await this.run(item, () => this.mySpace.request(item.id));
  }

  protected async cancel(item: CatalogueItem, requestId: string) {
    await this.run(item, () => this.mySpace.cancelRequest(requestId));
  }

  private async run(item: CatalogueItem, action: () => Promise<unknown>) {
    this.pending.set(item.id);
    this.errors.update(errors => ({ ...errors, [item.id]: '' }));
    try {
      await action();
    } catch (e) {
      this.errors.update(errors => ({ ...errors, [item.id]: problemDetail(e) }));
    } finally {
      this.pending.set(null);
    }
  }
}
