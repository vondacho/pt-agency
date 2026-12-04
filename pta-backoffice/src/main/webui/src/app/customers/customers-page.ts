import { Component, inject, resource, signal } from '@angular/core';
import { Router, RouterLink } from '@angular/router';

import { t, tp } from '../i18n/i18n';
import { CustomerRow, CustomersService } from './customers.service';

/** The customers by name, found by part of their name, e-mail or phone. */
@Component({
  selector: 'pta-customers-page',
  imports: [RouterLink],
  templateUrl: './customers-page.html',
})
export class CustomersPage {
  private readonly service = inject(CustomersService);
  private readonly router = inject(Router);

  protected readonly q = signal('');
  protected readonly t = t;
  protected readonly tp = tp;
  protected readonly customers = resource({ params: () => ({ q: this.q().trim() }), loader: ({ params }) => this.service.list(params.q) });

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
