import { Component, computed, DestroyRef, effect, ElementRef, inject, input, linkedSignal, resource, signal } from '@angular/core';

import { moment, money, problemDetail } from '../api';
import { type Key, lang, LANG_NAMES, languages, t } from '../i18n/i18n';
import { SortHeader, Sorting } from '@pta/webui-kit/sort';
import { Gift, GiftsService, NAVIGATE_AWAY } from './gifts.service';

/** The longest message to go with a gift. */
export const LONGEST_MESSAGE = 300;

/** How often, and how many times, a payment not settled yet is asked again. */
export const POLL_EVERY_MS = 2000;
export const POLL_TIMES = 30;

/** Passes and subscriptions the coach offers to an e-mail address, and pays: a link that gives them, once. */
@Component({
  selector: 'pta-gifts-page',
  imports: [SortHeader],
  templateUrl: './gifts-page.html',
  styles: '[data-again] { margin-bottom: 1rem; }',
})
export class GiftsPage {
  private readonly service = inject(GiftsService);
  private readonly navigateAway = inject(NAVIGATE_AWAY);
  private readonly host = inject<ElementRef<HTMLElement>>(ElementRef).nativeElement;

  /** back from the payment page: the order, or `cancelled` */
  readonly order = input<string>();
  readonly cancelled = input<string>();

  protected readonly t = t;
  protected readonly moment = moment;
  protected readonly money = money;
  protected readonly languages = languages;
  protected readonly langNames = LANG_NAMES;
  protected readonly longest = LONGEST_MESSAGE;

  protected readonly gifts = resource({ loader: () => this.service.mine() });
  protected readonly mine = computed(() => (this.gifts.hasValue() ? this.gifts.value() : undefined));
  protected readonly sorting = new Sorting<Gift>('gifts', {
    address: (g) => g.address, article: (g) => g.article, day: (g) => g.createdAt, state: (g) => g.state,
  }, { column: 'day', direction: 'descending' });
  protected readonly rows = computed(() => this.sorting.sort(this.mine()?.offered ?? []));

  protected readonly article = signal('');
  protected readonly price = computed(() => this.mine()?.articles?.find((a) => a.id === this.article())?.price);
  protected readonly address = signal('');
  protected readonly message = signal('');
  /** the e-mail's: the site's, whenever that changes, until another is picked */
  protected readonly language = linkedSignal<string>(() => lang());
  /** the gift being sent again, and to which address */
  protected readonly again = signal<{ id: string; address: string } | null>(null);
  protected readonly resending = computed(() => this.rows().find((g) => g.id === this.again()?.id && g.state === 'SENT'));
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
  }

  protected offer() {
    const address = this.address().trim();
    if (!address || !this.article()) return;
    return this.run(async () => {
      const page = await this.service.offer({ address, language: this.language(), message: this.message().trim(), article: this.article() });
      if (page) return this.navigateAway(page);
      this.address.set('');
      this.message.set('');
      this.error.set(t('gifts.notOpened'));
      this.gifts.reload();
    });
  }

  protected pay(g: Gift) {
    return this.run(async () => this.navigateAway(await this.service.pay(g.id, lang())));
  }

  /** Its form opens above the list, and takes the focus. */
  protected startAgain(g: Gift) {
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
