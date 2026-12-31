import { Component, computed, inject, signal } from '@angular/core';
import { ActivatedRoute, RouterLink } from '@angular/router';

import { moment, money, problemDetail } from '../api';
import { t } from '../i18n/i18n';
import { AuthService } from '../auth/auth.service';
import { COUNTRIES, countryName } from '../countries';
import { SortHeader, Sorting } from '@pta/webui-kit/sort';
import { MOST_PAYMENTS, Payment, PaymentsService, PaymentStatus } from './payments.service';

/**
 * Online payments: the business's customers pay it directly on its own Stripe account (Stripe Connect). Setting it up
 * happens on Stripe's pages; the business comes back here afterwards, or when the link has expired. Then, for its owner,
 * what was paid online.
 */
@Component({
  selector: 'pta-payments-page',
  imports: [RouterLink, SortHeader],
  templateUrl: './payments-page.html',
})
export class PaymentsPage {
  private readonly service = inject(PaymentsService);
  private readonly query = inject(ActivatedRoute).snapshot.queryParamMap;
  /** only the business's owner sets up where its money goes */
  protected readonly owner = inject(AuthService).owner;

  protected readonly status = signal<PaymentStatus | null>(null);
  protected readonly loadError = signal<string | null>(null);
  protected readonly error = signal<string | null>(null);
  protected readonly busy = signal(false);
  protected readonly country = signal('CH');
  protected readonly countries = COUNTRIES;
  protected readonly t = t;
  protected readonly countryName = countryName;
  /** back from Stripe's onboarding, or its link expired */
  protected readonly back = this.query.get('from') === 'stripe';
  protected readonly expired = this.query.has('expired');

  protected readonly received = signal<Payment[] | null>(null);
  protected readonly receivedError = signal<string | null>(null);
  protected readonly most = MOST_PAYMENTS;
  protected readonly sorting = new Sorting<Payment>('payments', {
    paid: (p) => p.paidAt, by: (p) => this.payer(p), article: (p) => p.articleName, amount: (p) => p.amount, state: (p) => p.state,
  }, { column: 'paid', direction: 'descending' });
  protected readonly rows = computed(() => this.sorting.sort(this.received() ?? []));
  protected readonly moment = moment;

  constructor() {
    this.service.status().then(s => this.status.set(s)).catch(e => this.loadError.set(problemDetail(e)));
    if (this.owner()) this.service.received().then(p => this.received.set(p)).catch(e => this.receivedError.set(problemDetail(e)));
  }

  protected payer(payment: Payment): string {
    return payment.team ? t('payments.team') : payment.former ? t('customer.former') : payment.payer ?? t('requests.customer');
  }

  protected price(payment: Payment): string {
    return money(payment.amount / 100, payment.currency);
  }

  /** Goes to Stripe's onboarding (a new link each time: they are used once). */
  protected async setUp() {
    this.busy.set(true);
    this.error.set(null);
    try {
      const fresh = this.status()?.account == null;
      this.go(await this.service.onboarding(fresh ? this.country() : null));
    } catch (e) {
      this.error.set(problemDetail(e));
      this.busy.set(false);
    }
  }

  /** Leaves for an address outside the back office. */
  protected go(url: string) {
    window.location.assign(url);
  }
}
