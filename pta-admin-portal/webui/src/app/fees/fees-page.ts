import { HttpClient } from '@angular/common/http';
import { Component, computed, inject, signal } from '@angular/core';
import { firstValueFrom } from 'rxjs';

import { money, problemDetail, today } from '../api';
import { t } from '../i18n/i18n';
import { SortHeader, Sorting } from '@pta/webui-kit/sort';

export interface FeesLine {
  business: string;
  name: string;
  currency: string;
  payments: number;
  amount: number;
  fees: number;
  refunded: number;
  feesBack: number;
  netFees: number;
}

export interface Fees {
  from: string;
  to: string;
  businesses: FeesLine[];
}

/** What the businesses took online over a period, and what the platform keeps of it, per currency. */
@Component({
  selector: 'pta-fees-page',
  imports: [SortHeader],
  templateUrl: './fees-page.html',
})
export class FeesPage {
  private readonly http = inject(HttpClient);

  protected readonly from = signal(today().slice(0, 8) + '01');
  protected readonly to = signal(today());
  protected readonly fees = signal<Fees | null>(null);
  protected readonly error = signal<string | null>(null);
  protected readonly money = money;
  protected readonly t = t;
  protected readonly sorting = new Sorting<FeesLine>('fees', {
    name: (l) => l.name, payments: (l) => l.payments, amount: (l) => l.amount, refunded: (l) => l.refunded,
    fees: (l) => l.fees, feesBack: (l) => l.feesBack, netFees: (l) => l.netFees,
  }, { column: 'name' });
  protected readonly lines = computed(() => this.sorting.sort(this.fees()?.businesses ?? []));
  /** the platform's net fees per currency */
  protected readonly totals = computed(() => {
    const totals = new Map<string, number>();
    for (const l of this.fees()?.businesses ?? []) totals.set(l.currency, (totals.get(l.currency) ?? 0) + l.netFees);
    return [...totals.entries()].map(([currency, net]) => ({ currency, net }));
  });
  /** "The platform keeps CHF 7.50 and €4.00." */
  protected readonly total = computed(() =>
    t('fees.total', { amounts: this.totals().map(x => money(x.net, x.currency)).join(` ${t('fees.and')} `) }));

  constructor() {
    void this.load();
  }

  protected async load() {
    this.error.set(null);
    try {
      this.fees.set(await firstValueFrom(this.http.get<Fees>('/api/fees', { params: { from: this.from(), to: this.to() } })));
    } catch (e) {
      this.error.set(problemDetail(e));
    }
  }
}
