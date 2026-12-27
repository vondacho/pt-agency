import { Component, inject, input, resource, signal } from '@angular/core';

import { problemDetail } from '../api';
import { t } from '../i18n/i18n';
import { AgendaService, EquipmentReport } from './agenda.service';

/** The equipment a session needs, and a word to the staff when some is damaged or missing. */
@Component({
  selector: 'pta-session-equipment',
  template: `
    @if (equipment.hasValue()) {
      @if (equipment.value(); as e) {
        @if (e.kinds.length) {
          <section class="panel" data-equipment>
            <h2>{{ t('equipment.title') }}</h2>
            @if (error(); as message) { <p class="message" role="alert">{{ message }}</p> }
            @if (done()) { <p class="message is-ok" role="status">{{ t('equipment.thanks') }}</p> }
            @if (e.needed.length) {
              <ul>@for (n of e.needed; track n.id) { <li>{{ n.name }}: {{ n.quantity }}</li> }</ul>
            } @else {
              <p class="muted">{{ t('equipment.nothing') }}</p>
            }
            @if (reporting()) {
              <form (submit)="$event.preventDefault(); send()">
                <div class="form">
                  <label class="field"><span>{{ t('equipment.which') }}</span>
                    <select name="equipment" (change)="which.set($any($event.target).value)">
                      @for (k of e.kinds; track k.id) { <option [value]="k.id" [selected]="k.id === which()">{{ k.name }}</option> }
                    </select></label>
                  <label class="field"><span>{{ t('equipment.problem') }}</span>
                    <select name="problem" (change)="problem.set($any($event.target).value)">
                      <option value="DAMAGED" [selected]="problem() === 'DAMAGED'">{{ t('equipment.damaged') }}</option>
                      <option value="MISSING" [selected]="problem() === 'MISSING'">{{ t('equipment.missing') }}</option>
                    </select></label>
                  <label class="field"><span>{{ t('equipment.number') }}</span>
                    <input type="number" name="quantity" min="1" max="10000" step="1" [value]="quantity()" (input)="quantity.set($any($event.target).value)"></label>
                  <label class="field wide"><span>{{ t('equipment.words') }}</span>
                    <input name="note" maxlength="300" [value]="note()" (input)="note.set($any($event.target).value)"></label>
                </div>
                <div class="actions">
                  <button type="submit" class="button is-primary" [disabled]="busy()">{{ t('equipment.send') }}</button>
                  <button type="button" class="button" [disabled]="busy()" (click)="reporting.set(false)">{{ t('equipment.cancel') }}</button>
                </div>
              </form>
            } @else {
              <button type="button" class="button" (click)="open(e.needed[0]?.id ?? e.kinds[0].id)">{{ t('equipment.report') }}</button>
            }
          </section>
        }
      }
    }
  `,
  styles: '.panel { margin-top: 1.5rem; } h2 { margin-top: 0; } .field { min-width: 0; } select { width: 100%; min-width: 0; } ul { margin: 0 0 1rem; padding-left: 1.2rem; }',
})
export class SessionEquipmentPanel {
  readonly session = input.required<string>();
  readonly business = input<string | null>(null);

  private readonly service = inject(AgendaService);
  /** when it cannot be told, the session shows without it */
  protected readonly equipment = resource({
    params: () => ({ session: this.session(), business: this.business() }),
    loader: ({ params }) => this.service.equipment(params.session, params.business),
  });

  protected readonly t = t;
  protected readonly reporting = signal(false);
  protected readonly which = signal('');
  protected readonly problem = signal<EquipmentReport['problem']>('DAMAGED');
  protected readonly quantity = signal('1');
  protected readonly note = signal('');
  protected readonly busy = signal(false);
  protected readonly error = signal('');
  protected readonly done = signal(false);

  protected open(kind: string) {
    this.which.set(kind);
    this.problem.set('DAMAGED');
    this.quantity.set('1');
    this.note.set('');
    this.error.set('');
    this.done.set(false);
    this.reporting.set(true);
  }

  protected async send() {
    if (this.busy()) return;
    const quantity = Number(this.quantity());
    if (!Number.isInteger(quantity) || quantity < 1) return this.error.set(t('equipment.needNumber'));
    this.busy.set(true);
    this.error.set('');
    try {
      await this.service.report(this.session(), { equipment: this.which(), problem: this.problem(), quantity, note: this.note().trim() }, this.business());
      this.reporting.set(false);
      this.done.set(true);
    } catch (e) {
      this.error.set(problemDetail(e));
    } finally {
      this.busy.set(false);
    }
  }
}
