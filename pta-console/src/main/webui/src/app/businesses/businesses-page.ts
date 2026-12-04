import { Component, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';

import { problemDetail } from '../api';
import { BusinessesService, Summary } from './businesses.service';

/** The platform's businesses: their status, currency, offer and hosts, and whether their sign-in exists. */
@Component({
  selector: 'pta-businesses-page',
  imports: [RouterLink],
  templateUrl: './businesses-page.html',
})
export class BusinessesPage {
  private readonly service = inject(BusinessesService);

  protected readonly businesses = signal<Summary[] | null>(null);
  protected readonly error = signal<string | null>(null);

  constructor() {
    this.service.all().then(list => this.businesses.set(list)).catch(e => this.error.set(problemDetail(e)));
  }

  protected hosts(b: Summary): string {
    return b.hosts.map(h => h.host).filter((h, i, all) => all.indexOf(h) === i).join(', ');
  }
}
