import { Component, inject, signal } from '@angular/core';
import { ActivatedRoute } from '@angular/router';

import { problemDetail } from '../api';
import { locale, t } from '../i18n/i18n';
import { AuthService } from '../auth/auth.service';
import { PaymentsService, PaymentStatus } from './payments.service';

export const COUNTRIES = ['CH', 'PT', 'FR', 'DE', 'AT', 'IT', 'ES', 'BE', 'LU'];

/**
 * Online payments: the business's customers pay it directly on its own Stripe account (Stripe Connect). Setting it up
 * happens on Stripe's pages; the business comes back here afterwards, or when the link has expired.
 */
@Component({
  selector: 'pta-payments-page',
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

  /** The country's name in the language, e.g. CH → Suisse in French. */
  protected countryName(code: string): string {
    return new Intl.DisplayNames([locale()], { type: 'region' }).of(code) ?? code;
  }
  /** back from Stripe's onboarding, or its link expired */
  protected readonly back = this.query.get('from') === 'stripe';
  protected readonly expired = this.query.has('expired');

  constructor() {
    this.service.status().then(s => this.status.set(s)).catch(e => this.loadError.set(problemDetail(e)));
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
