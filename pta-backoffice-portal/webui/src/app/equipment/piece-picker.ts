import { Component, computed, input, model } from '@angular/core';

import { t } from '../i18n/i18n';
import { Health, Piece } from './equipment.service';

/** Which of the numbered pieces at a place, in a condition. */
@Component({
  selector: 'pta-piece-picker',
  template: `
    <fieldset>
      <legend>{{ t('equipment.which') }}</legend>
      @for (n of there(); track n) {
        <label><input type="checkbox" name="piece" [value]="n" [checked]="chosen().includes(n)" (change)="toggle(n)"> {{ t('equipment.no', { n }) }}</label>
      } @empty { <p class="muted">{{ t('equipment.noPiece') }}</p> }
    </fieldset>
  `,
  styles: `
    fieldset { display: flex; flex-wrap: wrap; gap: 0.5rem 1.25rem; margin: 1rem 0 0; padding: 0; border: 0; min-width: 0; }
    legend { margin-bottom: 0.35rem; padding: 0; font-size: 0.8125rem; font-weight: 600; color: var(--text-secondary); }
    label { display: inline-flex; align-items: center; gap: 0.4rem; }
    p { margin: 0; }
  `,
})
export class PiecePicker {
  readonly pieces = input.required<Piece[]>();
  /** '': no fixed place */
  readonly venue = input('');
  readonly health = input.required<Health>();
  readonly chosen = model<number[]>([]);

  protected readonly t = t;
  protected readonly there = computed(() => this.pieces().filter(p => (p.venue ?? '') === this.venue() && p.health === this.health()).map(p => p.number));

  protected toggle(n: number) {
    this.chosen.update(all => (all.includes(n) ? all.filter(x => x !== n) : [...all, n]));
  }
}
