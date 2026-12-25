import { Component, computed, inject, input, resource } from '@angular/core';
import { RouterLink } from '@angular/router';

import { day, moment } from '../api';
import { t } from '../i18n/i18n';
import { SortHeader, Sorting } from '../sort';
import { Address, CustomersService, RequestRow, SubscriptionRow } from './customers.service';

/** A customer: contact details, subscriptions (current and past) and subscription requests. */
@Component({
  selector: 'pta-customer-page',
  imports: [RouterLink, SortHeader],
  templateUrl: './customer-page.html',
})
export class CustomerPage {
  private readonly service = inject(CustomersService);

  readonly id = input.required<string>();
  protected readonly customer = resource({ params: () => ({ id: this.id() }), loader: ({ params }) => this.service.get(params.id) });
  protected readonly subscriptionSorting = new Sorting<SubscriptionRow>('customer-subscriptions', {
    article: (s) => s.articleName, valid: (s) => s.from, used: (s) => s.credits ?? 0, status: (s) => !s.active,
  });
  protected readonly subscriptions = computed(() => this.subscriptionSorting.sort(this.customer.hasValue() ? this.customer.value().subscriptions : []));
  protected readonly requestSorting = new Sorting<RequestRow>('customer-requests', {
    requested: (r) => r.requestedAt, article: (r) => r.articleName, status: (r) => r.status,
  });
  protected readonly requests = computed(() => this.requestSorting.sort(this.customer.hasValue() ? this.customer.value().requests : []));

  protected day = day;
  protected moment = moment;
  protected readonly t = t;

  protected address(a?: Address): string {
    if (!a) return '';
    return [a.streetNo, [a.zip, a.city].filter(Boolean).join(' '), a.region, a.country].filter(Boolean).join(', ');
  }
}
