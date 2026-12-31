import { Component, computed, inject, resource, signal } from '@angular/core';
import { Router, RouterLink } from '@angular/router';

import { day, problemDetail } from '../api';
import { AuthService } from '../auth/auth.service';
import { t } from '../i18n/i18n';
import { SortHeader, Sorting } from '@pta/webui-kit/sort';
import { VenuesService } from '../venues/venues.service';
import { countOf, Equipment, EquipmentService, Shortage } from './equipment.service';
import { dueSoon, dueText } from './maintenance';
import { WorthPanel } from './prices';

/** The equipment the business owns: how many of each kind, in what health and where. */
@Component({
  selector: 'pta-equipment-page',
  imports: [RouterLink, SortHeader, WorthPanel],
  template: `
    <p><a routerLink="/venues">‹ {{ t('equipment.toVenues') }}</a></p>
    <div class="page-head">
      <h1>{{ t('equipment.title') }}</h1>
      <div class="row-actions">
        <a class="button" routerLink="/equipment/reports">{{ t('equipment.reports') }}@if (reports.value().length; as n) { ({{ n }}) }</a>
        <a class="button" routerLink="/equipment/needs">{{ t('equipment.needs') }}</a>
        <button type="button" class="button is-primary" (click)="adding.set(true)">{{ t('equipment.create') }}</button>
      </div>
    </div>
    <p class="muted">{{ t('equipment.lead') }}</p>
    @if (error(); as message) { <p class="message" role="alert">{{ message }}</p> }

    @if (adding()) {
      <form class="panel" (submit)="$event.preventDefault(); add(name.value, note.value)">
        <h2>{{ t('equipment.create') }}</h2>
        <div class="form">
          <label class="field"><span>{{ t('common.name') }}</span><input #name name="name" required maxlength="80" [placeholder]="t('equipment.example')"></label>
          <label class="field wide"><span>{{ t('equipment.note') }}</span><textarea #note name="note" maxlength="300"></textarea></label>
        </div>
        <div class="actions">
          <button type="submit" class="button is-primary" [disabled]="busy()">{{ t('common.save') }}</button>
          <button type="button" class="button" [disabled]="busy()" (click)="adding.set(false)">{{ t('venues.close') }}</button>
        </div>
      </form>
    }

    @if (all.error()) {
      <p class="message" role="alert">{{ t('equipment.unavailable') }}</p>
    } @else if (all.isLoading() && !all.hasValue()) {
      <p class="muted">{{ t('common.loading') }}</p>
    } @else {
      @if (owner() && known().length) { <section class="worth" [attr.aria-label]="t('equipment.prices')"><pta-equipment-worth /></section> }
      @if (rows().length) {
        <div class="scroll">
          <table class="list">
            <thead>
              <tr>
                <th ptaSort="name" [sorting]="sorting">{{ t('common.name') }}</th>
                <th ptaSort="total" [sorting]="sorting">{{ t('equipment.total') }}</th>
                <th ptaSort="state" [sorting]="sorting">{{ t('equipment.health') }}</th>
                <th>{{ t('equipment.where') }}</th>
              </tr>
            </thead>
            <tbody>
              @for (e of rows(); track e.id) {
                <tr [attr.data-equipment]="e.id">
                  <td><a [routerLink]="['/equipment', e.id]">{{ e.name }}</a>
                    @if (e.archived) { <span class="badge">{{ t('equipment.archived') }}</span> }
                    @if (e.note) { <div class="muted">{{ e.note }}</div> }</td>
                  <td>{{ countOf(e.stock) }}</td>
                  <td><div class="row-actions">
                    @if (countOf(e.stock, 'GOOD'); as n) { <span class="badge is-ok">{{ t('equipment.is.GOOD') }}: {{ n }}</span> }
                    @if (countOf(e.stock, 'WORN'); as n) { <span class="badge">{{ t('equipment.is.WORN') }}: {{ n }}</span> }
                    @if (countOf(e.stock, 'TO_REPAIR'); as n) { <span class="badge is-caution">{{ t('equipment.is.TO_REPAIR') }}: {{ n }}</span> }
                    @if (dueSoon(e)) { <span class="badge is-caution">{{ dueText(e) }}</span> }
                    @if (short().get(e.id); as s) { <span class="badge is-caution">{{ t('equipment.short', { n: s.missing, date: day(s.day) }) }}</span> }
                  </div></td>
                  <td>{{ where(e) }}</td>
                </tr>
              }
            </tbody>
          </table>
        </div>
      } @else {
        <p class="empty">{{ t('equipment.none') }}</p>
      }
      @if (archived()) {
        <p><button type="button" class="button" [attr.aria-pressed]="withArchived()" (click)="withArchived.set(!withArchived())">{{ t(withArchived() ? 'equipment.hideArchived' : 'equipment.showArchived') }} ({{ archived() }})</button></p>
      }
    }
  `,
  styles: '.row-actions .badge { margin: 0; white-space: nowrap; }',
})
export class EquipmentPage {
  private readonly service = inject(EquipmentService);
  private readonly venues = inject(VenuesService).venues;
  private readonly router = inject(Router);

  protected readonly t = t;
  protected readonly countOf = countOf;
  protected readonly dueSoon = dueSoon;
  protected readonly dueText = dueText;
  protected readonly owner = inject(AuthService).owner;
  protected readonly day = day;
  protected readonly adding = signal(false);
  protected readonly withArchived = signal(false);
  protected readonly busy = signal(false);
  protected readonly error = signal('');

  protected readonly all = resource({ loader: () => this.service.list() });
  protected readonly reports = this.service.openReports();
  private readonly shortages = resource({ loader: () => this.service.shortages() });
  /** the worst of the coming two weeks, by kind */
  protected readonly short = computed(() => {
    const worst = new Map<string, Shortage>();
    for (const s of this.shortages.hasValue() ? this.shortages.value() : []) {
      if (s.missing > (worst.get(s.equipment)?.missing ?? 0)) worst.set(s.equipment, s);
    }
    return worst;
  });
  protected readonly known = computed(() => (this.all.hasValue() ? this.all.value() : []));
  protected readonly archived = computed(() => this.known().filter(e => e.archived).length);
  protected readonly sorting = new Sorting<Equipment>('equipment', {
    name: e => e.name, total: e => countOf(e.stock), state: e => countOf(e.stock, 'TO_REPAIR') * 1e5 + countOf(e.stock, 'WORN'),
  }, { column: 'name' });
  protected readonly rows = computed(() => this.sorting.sort(this.known().filter(e => this.withArchived() || !e.archived)));

  /** How many at each place. */
  protected where(e: Equipment): string {
    const names = new Map((this.venues.hasValue() ? this.venues.value() : []).map(v => [v.id, v.name]));
    const places = new Map<string, number>();
    for (const s of e.stock) {
      const name = s.venue ? names.get(s.venue) ?? '…' : t('equipment.nowhere');
      places.set(name, (places.get(name) ?? 0) + s.quantity);
    }
    return [...places].map(([name, n]) => `${name}: ${n}`).join(' · ');
  }

  protected async add(name: string, note: string) {
    if (!name.trim() || this.busy()) return;
    this.busy.set(true);
    this.error.set('');
    try {
      // there, how many there are is told
      await this.router.navigate(['/equipment', (await this.service.add(name.trim(), note)).id]);
    } catch (e) {
      this.error.set(problemDetail(e));
    } finally {
      this.busy.set(false);
    }
  }
}
