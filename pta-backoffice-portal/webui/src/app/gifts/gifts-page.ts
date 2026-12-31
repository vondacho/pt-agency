import { Component, computed, DestroyRef, effect, ElementRef, inject, input, linkedSignal, resource, signal } from '@angular/core';
import { RouterLink } from '@angular/router';

import { moment, money, problemDetail } from '../api';
import { ArticlesService } from '../articles/articles.service';
import { AuthService } from '../auth/auth.service';
import { type Key, lang, LANG_NAMES, languages, t } from '../i18n/i18n';
import { SortHeader, Sorting } from '@pta/webui-kit/sort';
import { Gift, giftable, GiftsService, NAVIGATE_AWAY, Obstacle } from './gifts.service';

/** The longest message to go with a gift. */
export const LONGEST_MESSAGE = 300;

/** How often, and how many times, a payment not settled yet is asked again. */
export const POLL_EVERY_MS = 2000;
export const POLL_TIMES = 30;

/**
 * Passes and subscriptions offered to an e-mail address: a link that gives them, once. The owner's are free; the staff
 * pay theirs, and see theirs only.
 */
@Component({
  selector: 'pta-gifts-page',
  imports: [RouterLink, SortHeader],
  templateUrl: './gifts-page.html',
  styles: '[data-again], [data-refund] { margin-bottom: 1rem; }',
})
export class GiftsPage {
  private readonly service = inject(GiftsService);
  private readonly catalogue = inject(ArticlesService);
  protected readonly auth = inject(AuthService);

  private readonly navigateAway = inject(NAVIGATE_AWAY);
  private readonly host = inject<ElementRef<HTMLElement>>(ElementRef).nativeElement;

  /** back from the payment page: the order, or `cancelled` */
  readonly order = input<string>();
  readonly cancelled = input<string>();

  protected readonly t = t;
  protected readonly moment = moment;
  protected readonly languages = languages;
  protected readonly langNames = LANG_NAMES;
  protected readonly longest = LONGEST_MESSAGE;

  protected readonly kinds: Record<Gift['giverKind'], Key> = {
    OWNER: 'invitations.owner', STAFF: 'invitations.staff', COACH: 'invitations.coach', CUSTOMER: 'invitations.client',
  };

  protected giver(gift: Gift): string {
    return gift.giver ?? (gift.giverKind === 'CUSTOMER' ? t('customer.former') : '');
  }

  protected readonly gifts = resource({
    params: () => (this.auth.me()?.staff ? {} : undefined),
    loader: () => this.service.list(),
  });
  protected readonly sorting = new Sorting<Gift>('gifts', {
    address: (g) => g.address ?? g.customer?.name, article: (g) => g.article, by: (g) => this.giver(g), day: (g) => g.createdAt, state: (g) => g.state,
  }, { column: 'day', direction: 'descending' });
  protected readonly rows = computed(() => this.sorting.sort(this.gifts.hasValue() ? this.gifts.value() : []));

  /** null: gifts are possible; undefined: not known yet */
  protected readonly obstacle = signal<Obstacle | null | undefined>(undefined);
  /** the subscriptions and passes on sale to clients, but trials */
  protected readonly articles = signal<{ id: string; name: string; price: number }[] | null>(null);
  protected readonly price = computed(() => this.articles()?.find((a) => a.id === this.article())?.price);

  protected readonly article = signal('');
  protected readonly address = signal('');
  protected readonly message = signal('');
  /** the e-mail's: the site's, whenever that changes, until another is picked */
  protected readonly language = linkedSignal<string>(() => lang());
  /** the gift being sent again, and to which address */
  protected readonly again = signal<{ id: string; address: string } | null>(null);
  protected readonly resending = computed(() => this.rows().find((g) => g.id === this.again()?.id && g.state === 'SENT'));
  /** the paid gift about to be cancelled and refunded, once confirmed */
  private readonly refundingId = signal<string | null>(null);
  protected readonly refunding = computed(() => this.rows().find((g) => g.id === this.refundingId() && g.refundable));
  /** how the payment they come back from goes */
  protected readonly payment = signal<Key | null>(null);
  private gone = false;
  protected readonly busy = signal(false);
  protected readonly error = signal('');
  protected readonly done = signal('');

  constructor() {
    inject(DestroyRef).onDestroy(() => (this.gone = true));
    let back = false;
    effect(() => {
      const [order, cancelled] = [this.order(), this.cancelled()];
      if (back || !(order || cancelled)) return;
      back = true;
      this.payment.set(order ? 'gifts.confirming' : 'gifts.notCharged');
      if (order) void this.follow(order);
    });
    let asked = false;
    effect(() => {
      if (!this.auth.me()?.staff || asked) return;
      const owner = this.auth.owner();
      asked = true;
      void this.run(async () => {
        const [obstacle, all] = await Promise.all([this.service.obstacle(), this.catalogue.list(null)]);
        this.articles.set(all
          .filter((a) => giftable(a) && (owner || a.price > 0))
          .map((a) => ({ id: a.id!, name: a.name, price: a.price })));
        this.obstacle.set(obstacle);
      });
    });
  }

  protected offer() {
    const address = this.address().trim();
    if (!address || !this.article()) return;
    return this.run(async () => {
      const gift = await this.service.offer({ address, language: this.language(), message: this.message().trim(), article: this.article() });
      if (gift.checkoutUrl) return this.navigateAway(gift.checkoutUrl);
      this.address.set('');
      this.message.set('');
      if (!this.auth.owner()) this.error.set(t('gifts.notOpened'));
      else this.done.set(t('gifts.sent', { address: gift.address ?? address }));
      this.gifts.reload();
    });
  }

  protected pay(g: Gift) {
    return this.run(async () => this.navigateAway(await this.service.pay(g.id, lang())));
  }

  /** Asked to confirm above the list: money goes back. */
  protected startRefund(g: Gift | null) {
    this.again.set(null);
    this.refundingId.set(g?.id ?? null);
    if (g) setTimeout(() => this.host.querySelector<HTMLElement>('[data-refund] button')?.focus());
  }

  protected refund(g: Gift) {
    return this.run(async () => {
      try {
        const { amount, currency } = await this.service.refund(g.id);
        this.done.set(t('gifts.refundedNow', { amount: money(amount / 100, currency) }));
      } finally {
        this.refundingId.set(null);
        this.gifts.reload();
      }
    });
  }

  protected paid(g: Gift): string {
    return g.amount ? money(g.amount / 100, g.currency ?? this.auth.currency()) : '';
  }

  protected amount(price: number): string {
    return money(price, this.auth.currency());
  }

  /** Its form opens above the list, and takes the focus. */
  protected startAgain(g: Gift) {
    this.refundingId.set(null);
    this.again.set({ id: g.id, address: g.address ?? '' });
    setTimeout(() => this.host.querySelector<HTMLInputElement>('[name=newAddress]')?.focus());
  }

  protected sendAgain() {
    const { id, address } = this.again()!;
    if (!address.trim()) return;
    return this.run(async () => {
      const gift = await this.service.sendAgain(id, address.trim());
      this.again.set(null);
      this.done.set(t('gifts.sentAgain', { address: gift.address ?? address }));
      this.gifts.reload();
    });
  }

  protected cancel(g: Gift) {
    return this.run(async () => {
      await this.service.cancel(g.id);
      // back from the payment page, it said that this gift waits
      this.payment.set(null);
      this.done.set(t('gifts.cancelled', { address: g.address ?? '' }));
      this.gifts.reload();
    });
  }

  /** Back from the payment page: how the payment goes, asked again a few times while it is on its way. */
  private async follow(order: string) {
    for (let attempt = 0; attempt < POLL_TIMES && !this.gone; attempt++) {
      const status = await this.service.payment(order).catch(() => undefined);
      if (status && status !== 'PENDING' && status !== 'PAID') {
        this.payment.set(status === 'ACTIVATED' ? 'gifts.paid' : status === 'REFUNDED' ? 'gifts.returned' : 'gifts.notCharged');
        this.gifts.reload();
        return;
      }
      if (!status) break;
      await new Promise((r) => setTimeout(r, POLL_EVERY_MS));
    }
    this.payment.set('gifts.paymentLate');
  }

  private async run(action: () => Promise<void>) {
    this.busy.set(true);
    this.error.set('');
    this.done.set('');
    try {
      await action();
    } catch (e) {
      this.error.set(problemDetail(e));
    } finally {
      this.busy.set(false);
    }
  }
}
