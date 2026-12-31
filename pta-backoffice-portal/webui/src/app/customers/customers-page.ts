import { Component, computed, inject, resource, signal } from '@angular/core';
import { Router, RouterLink } from '@angular/router';

import { AuthService } from '../auth/auth.service';
import { t, tp } from '../i18n/i18n';
import { SortHeader, Sorting } from '@pta/webui-kit/sort';
import { CustomerRow, CustomersService } from './customers.service';

/** The customers by name, found by part of their name, e-mail or phone. */
@Component({
  selector: 'pta-customers-page',
  imports: [RouterLink, SortHeader],
  templateUrl: './customers-page.html',
})
export class CustomersPage {
  private readonly service = inject(CustomersService);
  private readonly router = inject(Router);
  protected readonly auth = inject(AuthService);

  protected readonly q = signal('');
  protected readonly t = t;
  protected readonly tp = tp;
  /** The accounts closed instead: the owner's to see. */
  protected readonly closed = signal(false);
  protected readonly customers = resource({
    params: () => ({ q: this.q().trim(), closed: this.closed() }), loader: ({ params }) => this.service.list(params.q, params.closed),
  });
  protected readonly sorting = new Sorting<CustomerRow>('customers', {
    name: (c) => c.former ? undefined : `${c.lastName} ${c.firstName}`, email: (c) => c.email, phone: (c) => c.phone, city: (c) => c.city,
  }, { column: 'name' });
  protected readonly rows = computed(() => this.sorting.sort(this.customers.hasValue() ? this.customers.value() : []));

  private timer?: ReturnType<typeof setTimeout>;

  /** Searches once the staff member stops typing. */
  protected search(value: string) {
    clearTimeout(this.timer);
    this.timer = setTimeout(() => this.q.set(value), 250);
  }

  protected open(customer: CustomerRow) {
    this.router.navigate(['/customers', customer.id]);
  }
}
