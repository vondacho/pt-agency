import { Component, computed, DestroyRef, effect, inject, input, signal } from '@angular/core';
import { RouterLink } from '@angular/router';

import { t } from '../i18n/i18n';
import { shortDate } from '../me/my-space.model';
import { MySubscriptionsService } from '../me/my-space.service';
import { amount, MyPayments, PaymentService } from './payment.service';

/** How often, and how many times, a payment not settled yet is asked again. */
export const POLL_EVERY_MS = 2000;
export const POLL_TIMES = 30;

/**
 * Back from Stripe: the payment's outcome. Stripe tells pta-invoicing within seconds; until then the page asks again.
 * A reference paid later (Multibanco) stays pending: the page says so once it stops asking.
 */
@Component({
  selector: 'pta-payment-page',
  imports: [RouterLink],
  templateUrl: './payment-page.html',
  styleUrl: './payment-page.scss',
})
export class PaymentPage {
  protected readonly t = t;
  /** The payment (order) id, from `?order=`. */
  readonly order = input<string>();

  private readonly payments = inject(PaymentService);
  private readonly subscriptions = inject(MySubscriptionsService);
  private readonly myPayments = inject(MyPayments);
  protected readonly payment = this.payments.paymentOf(this.order);
  private readonly polls = signal(0);

  protected readonly value = computed(() => (this.payment.hasValue() ? this.payment.value() : undefined));
  /** Paid, but the subscription is not there yet; or not settled at all. */
  protected readonly waiting = computed(() => {
    const payment = this.value();
    return payment != null && !payment.refunding && (payment.status === 'PENDING' || payment.status === 'PAID');
  });
  protected readonly gaveUp = computed(() => this.waiting() && this.polls() >= POLL_TIMES);

  protected readonly amount = amount;
  protected readonly shortDate = shortDate;

  constructor() {
    const timer = setInterval(() => {
      if (this.waiting() && this.polls() < POLL_TIMES && !this.payment.isLoading()) {
        this.polls.update(n => n + 1);
        this.payment.reload();
      }
    }, POLL_EVERY_MS);
    inject(DestroyRef).onDestroy(() => clearInterval(timer));
    // once activated, My space and the shop show the new subscription
    effect(() => {
      if (this.value()?.status === 'ACTIVATED') {
        this.subscriptions.subscriptions.reload();
        this.myPayments.payments.reload();
      }
    });
  }
}
