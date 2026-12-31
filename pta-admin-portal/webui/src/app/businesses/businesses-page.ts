import { Component, computed, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';

import { problemDetail } from '../api';
import { Key, t } from '../i18n/i18n';
import { SortHeader, Sorting } from '@pta/webui-kit/sort';
import { BusinessesService, Summary } from './businesses.service';

/** The platform's businesses: their status, currency, offer and hosts, and whether their sign-in exists. */
@Component({
  selector: 'pta-businesses-page',
  imports: [RouterLink, SortHeader],
  templateUrl: './businesses-page.html',
})
export class BusinessesPage {
  private readonly service = inject(BusinessesService);

  protected readonly businesses = signal<Summary[] | null>(null);
  protected readonly error = signal<string | null>(null);

  constructor() {
    void this.load();
  }

  protected async load() {
    this.error.set(null);
    await this.service.all().then(list => this.businesses.set(list)).catch(e => this.error.set(problemDetail(e)));
  }

  protected readonly t = t;
  protected readonly sorting = new Sorting<Summary>('businesses', {
    name: (b) => b.name, status: (b) => b.status, currency: (b) => b.currency, offer: (b) => this.offer(b),
    languages: (b) => this.langs(b), hosts: (b) => this.hosts(b), signIn: (b) => b.signIn,
  }, { column: 'name' });
  protected readonly rows = computed(() => this.sorting.sort(this.businesses() ?? []));

  protected offer(b: Summary): string {
    return b.offerings.map(o => t(`offerings.${o}` as Key)).join(', ');
  }

  protected langs(b: Summary): string {
    return (b.languages?.length ? b.languages : ['fr', 'en', 'de', 'es', 'pt']).map(l => l.toUpperCase()).join(' ');
  }

  protected hosts(b: Summary): string {
    return b.hosts.map(h => h.host).filter((h, i, all) => all.indexOf(h) === i).join(', ');
  }
}
