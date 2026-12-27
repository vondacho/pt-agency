import { Component, computed, inject, input, output, signal } from '@angular/core';

import { day, problemDetail } from '../api';
import { AuthService } from '../auth/auth.service';
import { t } from '../i18n/i18n';
import { addDays, today } from '../sessions/calendar';
import { amount, countOf, Equipment, EquipmentService } from './equipment.service';

/** Late, due within 30 days, or neither. */
export function dueSoon(e: Equipment): 'late' | 'soon' | null {
  if (!e.maintenanceDue || e.archived) return null;
  if (e.maintenanceDue < today()) return 'late';
  return e.maintenanceDue <= addDays(today(), 30) ? 'soon' : null;
}

export function dueText(e: Equipment): string {
  return t(dueSoon(e) === 'late' ? 'equipment.late' : 'equipment.due', { date: day(e.maintenanceDue!) });
}

/** When a kind is to be maintained, and that it was. */
@Component({
  selector: 'pta-equipment-maintenance',
  template: `
    <h2>{{ t('equipment.maintenance') }}</h2>
    <p>
      @if (item().maintenanceDue) { <span class="badge" [class.is-caution]="soon()">{{ due() }}</span> }
      @else { <span class="muted">{{ t('equipment.notPlanned') }}</span> }
      @if (item().maintained; as last) { <span class="muted"> · {{ t('equipment.lastDone', { date: day(last) }) }}</span> }
    </p>
    @if (error(); as message) { <p class="message" role="alert">{{ message }}</p> }
    @if (doing()) {
      <form class="panel" (submit)="$event.preventDefault(); save(on.value, words.value, cost())">
        <div class="form">
          <label class="field"><span>{{ t('common.day') }}</span><input #on type="date" name="day" required [max]="now" [value]="now"></label>
          @if (owner()) {
            <label class="field"><span>{{ t('equipment.cost') }} ({{ currency() }})</span><input name="cost" inputmode="decimal" [value]="cost()" (input)="cost.set($any($event.target).value)"></label>
          }
          <label class="field wide"><span>{{ t('equipment.words') }}</span><input #words name="note" maxlength="300"></label>
        </div>
        <div class="actions">
          <button type="submit" class="button is-primary" [disabled]="busy()">{{ t('common.save') }}</button>
          <button type="button" class="button" [disabled]="busy()" (click)="doing.set(false)">{{ t('venues.close') }}</button>
        </div>
      </form>
    } @else if (any()) {
      <button type="button" class="button" (click)="cost.set(''); doing.set(true)">{{ t('equipment.markDone') }}</button>
    }
  `,
  styles: ':host { display: block; margin-bottom: 1.5rem; }',
})
export class Maintenance {
  readonly item = input.required<Equipment>();
  readonly changed = output();

  private readonly service = inject(EquipmentService);
  private readonly auth = inject(AuthService);
  protected readonly owner = this.auth.owner;
  protected readonly currency = this.auth.currency;
  protected readonly t = t;
  protected readonly day = day;
  protected readonly now = today();
  protected readonly soon = computed(() => !!dueSoon(this.item()));
  protected readonly due = computed(() => dueText(this.item()));
  protected readonly any = computed(() => countOf(this.item().stock) > 0);
  protected readonly doing = signal(false);
  protected readonly cost = signal('');
  protected readonly busy = signal(false);
  protected readonly error = signal('');

  protected async save(on: string, note: string, typed: string) {
    if (this.busy() || !on) return;
    const cost = amount(typed);
    if (cost === undefined) return this.error.set(t('equipment.needAmount'));
    this.busy.set(true);
    this.error.set('');
    try {
      await this.service.maintained(this.item().id, { day: on, note: note.trim() || null, ...(cost != null && { cost }) });
      this.doing.set(false);
      this.changed.emit();
    } catch (e) {
      this.error.set(problemDetail(e));
    } finally {
      this.busy.set(false);
    }
  }
}
