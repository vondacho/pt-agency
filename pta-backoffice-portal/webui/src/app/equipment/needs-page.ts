import { Component, computed, inject, resource, signal } from '@angular/core';
import { RouterLink } from '@angular/router';

import { problemDetail } from '../api';
import { t } from '../i18n/i18n';
import { SessionsService } from '../sessions/sessions.service';
import { EquipmentService, Need } from './equipment.service';

/** A need while it is typed. */
interface Row {
  equipment: string;
  quantity: string;
  per: Need['per'];
}

/** What each class needs of the equipment: what the usage and the shortages come from. */
@Component({
  selector: 'pta-equipment-needs-page',
  imports: [RouterLink],
  template: `
    <p><a routerLink="/equipment">‹ {{ t('equipment.back') }}</a></p>
    <div class="page-head"><h1>{{ t('equipment.needs') }}</h1></div>
    <p class="muted">{{ t('equipment.needsLead') }}</p>
    @if (error(); as message) { <p class="message is-kept" role="alert">{{ message }}</p> }
    @if (done(); as message) { <p class="message is-ok is-kept" role="status">{{ message }}</p> }

    @if (unavailable()) {
      <p class="message" role="alert">{{ t('equipment.unavailable') }}</p>
    } @else if (loading()) {
      <p class="muted">{{ t('common.loading') }}</p>
    } @else {
      @for (c of classes.value(); track c.id) {
        <section class="panel" [attr.data-class]="c.id">
          <div class="page-head">
            <h2>{{ c.name }}</h2>
            @if (editing() !== c.id) {
              <button type="button" class="button" [disabled]="busy()" [attr.aria-label]="t('venues.changeNamed', { name: c.name })" (click)="edit(c.id!)">{{ t('venues.change') }}</button>
            }
          </div>
          @if (editing() === c.id) {
            <form (submit)="$event.preventDefault(); save(c.id!)">
              @for (row of rows(); track $index; let i = $index) {
                <div class="form">
                  <label class="field"><span>{{ t('equipment.kind') }}</span>
                    <select name="equipment" (change)="set(i, { equipment: $any($event.target).value })">
                      <option value="" [selected]="!row.equipment">{{ t('common.choose') }}</option>
                      @for (e of offered(row.equipment); track e.id) { <option [value]="e.id" [selected]="e.id === row.equipment">{{ e.name }}</option> }
                    </select></label>
                  <label class="field"><span>{{ t('equipment.number') }}</span>
                    <input type="number" name="quantity" min="1" max="10000" step="1" [value]="row.quantity" (input)="set(i, { quantity: $any($event.target).value })"></label>
                  <label class="field"><span>{{ t('equipment.forWhom') }}</span>
                    <select name="per" (change)="set(i, { per: $any($event.target).value })">
                      <option value="PARTICIPANT" [selected]="row.per === 'PARTICIPANT'">{{ t('equipment.perParticipant') }}</option>
                      <option value="SESSION" [selected]="row.per === 'SESSION'">{{ t('equipment.perSession') }}</option>
                    </select></label>
                  <button type="button" class="button drop" (click)="drop(i)">{{ t('common.remove') }}</button>
                </div>
              }
              <div class="actions">
                <button type="submit" class="button is-primary" [disabled]="busy()">{{ t('common.save') }}</button>
                <button type="button" class="button" data-add (click)="add()">{{ t('equipment.addNeed') }}</button>
                <button type="button" class="button" [disabled]="busy()" (click)="editing.set(null)">{{ t('venues.close') }}</button>
              </div>
            </form>
          } @else {
            @for (n of of(c.id!); track n.equipment) {
              <p>{{ nameOf(n.equipment) }}: {{ n.quantity }} {{ t(n.per === 'SESSION' ? 'equipment.perSession' : 'equipment.perParticipant') }}</p>
            } @empty { <p class="muted">{{ t('equipment.needsNothing') }}</p> }
          }
        </section>
      } @empty { <p class="empty">{{ t('equipment.noClass') }}</p> }
    }
  `,
  styles: '.panel { margin-bottom: 1rem; } .field { min-width: 0; } select { width: 100%; min-width: 0; } form .form + .form { margin-top: 1rem; padding-top: 1rem; border-top: 1px solid var(--border); } .drop { align-self: end; justify-self: start; }',
})
export class NeedsPage {
  private readonly service = inject(EquipmentService);
  protected readonly classes = inject(SessionsService).articles;
  private readonly all = resource({ loader: () => Promise.all([this.service.list(), this.service.needs()]) });

  protected readonly t = t;
  protected readonly loading = computed(() => this.classes.isLoading() || this.all.isLoading() && !this.all.hasValue());
  /** without what is saved, a save would erase it */
  protected readonly unavailable = computed(() => !!this.classes.error() || !!this.all.error());
  private readonly kinds = computed(() => (this.all.hasValue() ? this.all.value()[0] : []));
  protected readonly editing = signal<string | null>(null);
  protected readonly rows = signal<Row[]>([]);
  protected readonly busy = signal(false);
  protected readonly error = signal('');
  protected readonly done = signal('');

  protected of(article: string): Need[] {
    return (this.all.hasValue() ? this.all.value()[1] : []).find(n => n.article === article)?.needs ?? [];
  }

  protected nameOf(equipment: string): string {
    return this.kinds().find(e => e.id === equipment)?.name ?? '…';
  }

  /** Those in use, and the one chosen. */
  protected offered(chosen: string) {
    return this.kinds().filter(e => !e.archived || e.id === chosen);
  }

  protected edit(article: string) {
    this.error.set('');
    this.done.set('');
    // one removed since is forgotten
    this.rows.set(this.of(article).filter(n => this.kinds().some(e => e.id === n.equipment)).map(n => ({ ...n, quantity: String(n.quantity) })));
    if (!this.rows().length) this.add();
    this.editing.set(article);
  }

  protected add() {
    this.rows.update(rows => [...rows, { equipment: '', quantity: '1', per: 'PARTICIPANT' }]);
  }

  protected set(i: number, change: Partial<Row>) {
    this.rows.update(rows => rows.map((r, at) => (at === i ? { ...r, ...change } : r)));
  }

  protected drop(i: number) {
    this.rows.update(rows => rows.filter((_, at) => at !== i));
  }

  protected async save(article: string) {
    if (this.busy()) return;
    this.error.set('');
    this.done.set('');
    // a line where nothing is chosen says nothing
    const needs = this.rows().filter(r => r.equipment).map(r => ({ equipment: r.equipment, quantity: Number(r.quantity), per: r.per }));
    if (needs.some(n => !Number.isInteger(n.quantity) || n.quantity < 1)) return this.error.set(t('equipment.needNumber'));
    if (new Set(needs.map(n => n.equipment)).size < needs.length) return this.error.set(t('equipment.twice'));
    this.busy.set(true);
    try {
      const saved = await this.service.need(article, needs);
      this.all.update(all => all && [all[0], [...all[1].filter(n => n.article !== article), saved]]);
      this.editing.set(null);
      this.done.set(t('equipment.saved'));
    } catch (e) {
      this.error.set(problemDetail(e));
    } finally {
      this.busy.set(false);
    }
  }
}
