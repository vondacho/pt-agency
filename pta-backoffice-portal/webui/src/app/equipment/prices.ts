import { Component, computed, inject, input, output, resource, signal } from '@angular/core';

import { day, money, problemDetail } from '../api';
import { AuthService } from '../auth/auth.service';
import { t, tp } from '../i18n/i18n';
import { today } from '../sessions/calendar';
import { amount, Equipment, EquipmentService, Worth } from './equipment.service';

/** What the equipment cost, is worth today and on a day of the owner's choice: of one kind, or of all. */
@Component({
  selector: 'pta-equipment-worth',
  template: `
    @if (now.error() || then.error()) {
      <p class="message" role="alert">{{ t('equipment.unavailable') }}</p>
    } @else {
      <dl data-worth>
        <div><dt>{{ t('equipment.paid') }}</dt><dd>{{ paid().paid }}</dd></div>
        <div><dt>{{ t('equipment.worthToday') }}</dt><dd>{{ paid().value }}</dd></div>
        <div><dt><label>{{ t('equipment.worthOn') }} <input type="date" name="on" [value]="on()" (change)="$any($event.target).value && on.set($any($event.target).value)"></label></dt>
          <dd>{{ later().value }}</dd></div>
      </dl>
      @if (paid().unpriced; as n) { <p class="muted">{{ tp('equipment.unpriced', n) }}</p> }
    }
  `,
  styles: `
    dl { display: flex; flex-wrap: wrap; gap: 1rem 2.5rem; margin: 0 0 0.75rem; }
    dl > div { display: flex; flex-direction: column; justify-content: space-between; gap: 0.25rem; }
    dt { font-size: 0.8125rem; color: var(--text-secondary); }
    dd { margin: 0; font-size: 1.125rem; font-weight: 650; font-variant-numeric: tabular-nums; }
    input { font: inherit; padding: 0.2rem 0.4rem; border: 1px solid var(--border); border-radius: 0.4rem; background: var(--surface); color: var(--text); }
  `,
})
export class WorthPanel {
  /** null: all kinds */
  readonly equipment = input<string | null>(null);
  /** what it comes from changed: asked again when another value is given */
  readonly of = input<unknown>();

  private readonly service = inject(EquipmentService);
  private readonly auth = inject(AuthService);
  protected readonly t = t;
  protected readonly tp = tp;
  protected readonly on = signal(`${today().slice(0, 4)}-12-31`);
  protected readonly now = resource({ params: () => ({ of: this.of() }), loader: () => this.service.value(today()) });
  protected readonly then = resource({ params: () => ({ of: this.of(), on: this.on() }), loader: ({ params }) => this.service.value(params.on) });
  protected readonly paid = computed(() => this.sum(this.now.hasValue() ? this.now.value() : null));
  protected readonly later = computed(() => this.sum(this.then.hasValue() ? this.then.value() : null));

  private sum(all: Worth[] | null) {
    const its = (all ?? []).filter(w => !this.equipment() || w.equipment === this.equipment());
    const told = (n: number) => (all ? money(n, this.auth.currency()) : '…');
    const total = (of: (w: Worth) => number) => its.reduce((n, w) => n + of(w), 0);
    return { paid: told(total(w => w.paid)), value: told(total(w => w.value)), unpriced: total(w => w.unpriced) };
  }
}

/** When the pieces of a kind were bought and what one cost: told and corrected by the owner. */
@Component({
  selector: 'pta-equipment-prices',
  imports: [WorthPanel],
  template: `
    <h2>{{ t('equipment.prices') }}</h2>
    <p class="muted">{{ t('equipment.pricesLead') }}</p>
    <pta-equipment-worth [equipment]="item().id" [of]="item()" />
    @if (error(); as message) { <p class="message" role="alert">{{ message }}</p> }
    @if (rows().length) {
      <div class="scroll">
        <table class="list" data-purchases>
          <thead><tr><th>{{ t('equipment.bought') }}</th><th class="num">{{ t('equipment.left') }}</th><th class="num">{{ t('equipment.price') }}</th><th></th></tr></thead>
          <tbody>
            @for (r of rows(); track r.id) {
              <tr>
                <td>{{ r.bought ? day(r.bought) : t('equipment.notTold') }}</td>
                <td class="num">{{ r.left }}</td>
                <td class="num">{{ r.price == null ? '–' : money(r.price, currency()) }}</td>
                <td><button type="button" class="button" [disabled]="busy()" (click)="edit(r.id)">{{ t(r.id ? 'venues.change' : 'equipment.tell') }}</button></td>
              </tr>
            }
          </tbody>
        </table>
      </div>
    }
    @if (row(); as r) {
      <form class="panel" (submit)="$event.preventDefault(); save(r.id, on.value, r.id ? r.left : +number.value)">
        <div class="form">
          <label class="field"><span>{{ t('equipment.bought') }}</span><input #on type="date" name="bought" required [max]="today" [value]="r.bought ?? today"></label>
          <label class="field"><span>{{ t('equipment.price') }} ({{ currency() }})</span><input name="price" inputmode="decimal" [value]="price()" (input)="price.set($any($event.target).value)"></label>
          <label class="field" [hidden]="r.id"><span>{{ t('equipment.number') }}</span><input #number type="number" name="quantity" min="1" [max]="r.left" [value]="r.left"></label>
        </div>
        <div class="actions">
          <button type="submit" class="button is-primary" [disabled]="busy()">{{ t('common.save') }}</button>
          <button type="button" class="button" [disabled]="busy()" (click)="editing.set(null)">{{ t('venues.close') }}</button>
        </div>
      </form>
    }
  `,
  styles: ':host { display: block; margin-bottom: 1.5rem; } .panel { margin-top: 1rem; } [hidden] { display: none; }',
})
export class Prices {
  readonly item = input.required<Equipment>();
  readonly changed = output();

  private readonly service = inject(EquipmentService);
  protected readonly currency = inject(AuthService).currency;
  protected readonly t = t;
  protected readonly day = day;
  protected readonly money = money;
  protected readonly today = today();
  /** each purchase, and first those of none known (no id) */
  protected readonly rows = computed(() => [
    ...(this.item().unknown ? [{ id: '', bought: null, price: null, left: this.item().unknown! }] : []), ...this.item().purchases ?? [],
  ]);
  protected readonly editing = signal<string | null>(null);
  protected readonly row = computed(() => this.rows().find(r => r.id === this.editing()));
  protected readonly price = signal('');
  protected readonly busy = signal(false);
  protected readonly error = signal('');

  protected edit(id: string) {
    this.error.set('');
    this.price.set(String(this.rows().find(r => r.id === id)?.price ?? ''));
    this.editing.set(id);
  }

  protected async save(purchase: string, bought: string, quantity: number) {
    if (this.busy() || !bought) return;
    const price = amount(this.price());
    if (price === undefined) return this.error.set(t('equipment.needAmount'));
    if (!Number.isInteger(quantity) || quantity < 1) return this.error.set(t('equipment.needNumber'));
    this.busy.set(true);
    this.error.set('');
    try {
      await this.service.bought(this.item().id, purchase || null, { bought, price, ...(!purchase && { quantity }) });
      this.editing.set(null);
      this.changed.emit();
    } catch (e) {
      this.error.set(problemDetail(e));
    } finally {
      this.busy.set(false);
    }
  }
}
