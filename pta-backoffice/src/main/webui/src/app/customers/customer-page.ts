import { Component, inject, input, resource } from '@angular/core';
import { RouterLink } from '@angular/router';

import { day, moment } from '../api';
import { t } from '../i18n/i18n';
import { Address, CustomersService } from './customers.service';

/** A customer: contact details, subscriptions (current and past) and subscription requests. */
@Component({
  selector: 'pta-customer-page',
  imports: [RouterLink],
  templateUrl: './customer-page.html',
})
export class CustomerPage {
  private readonly service = inject(CustomersService);

  readonly id = input.required<string>();
  protected readonly customer = resource({ params: () => ({ id: this.id() }), loader: ({ params }) => this.service.get(params.id) });

  protected day = day;
  protected moment = moment;
  protected readonly t = t;

  protected address(a?: Address): string {
    if (!a) return '';
    return [a.streetNo, [a.zip, a.city].filter(Boolean).join(' '), a.region, a.country].filter(Boolean).join(', ');
  }
}
