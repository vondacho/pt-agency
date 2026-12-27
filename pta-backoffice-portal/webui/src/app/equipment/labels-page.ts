import { Component, computed, inject, input, resource, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { encode } from 'uqr';

import { t } from '../i18n/i18n';
import { EquipmentService } from './equipment.service';

/** A QR code as a path of squares, with the margin readers need. */
export function qrPath(text: string): { path: string; size: number } {
  const { data } = encode(text, { ecc: 'M', border: 4 });
  return { path: data.flatMap((row, y) => row.flatMap((dark, x) => (dark ? [`M${x} ${y}h1v1h-1z`] : []))).join(''), size: data.length };
}

/** Labels to print and stick on the equipment: their code opens its page, or its piece's. */
@Component({
  selector: 'pta-equipment-labels-page',
  imports: [RouterLink],
  template: `
    <div class="no-print">
      <p><a [routerLink]="['/equipment', id()]">‹ {{ item.hasValue() ? item.value().name : t('equipment.title') }}</a></p>
      <div class="page-head">
        <h1>{{ t('equipment.labels') }}</h1>
        <button type="button" class="button is-primary" [disabled]="!labels().length" (click)="print()">{{ t('equipment.print') }}</button>
      </div>
      <p class="muted">{{ t('equipment.labelsLead') }}</p>
    </div>
    @if (item.error()) {
      <p class="message" role="alert">{{ t('equipment.unavailable') }}</p>
    } @else if (item.hasValue()) {
      <div class="choice no-print">
        @if (item.value().labelled) {
          @for (p of item.value().pieces; track p.number) {
            <label><input type="checkbox" name="piece" [value]="p.number" [checked]="!left().includes(p.number)" (change)="toggle(p.number)"> {{ t('equipment.no', { n: p.number }) }}</label>
          } @empty { <p class="empty">{{ t('equipment.noneYet') }}</p> }
        } @else {
          <label class="field"><span>{{ t('equipment.copies') }}</span>
            <input type="number" name="copies" min="1" max="200" [value]="copies()" (input)="count($any($event.target).value)"></label>
        }
      </div>
      <div class="labels">
        @for (label of labels(); track $index) {
          <div class="label">
            <svg [attr.viewBox]="'0 0 ' + label.qr.size + ' ' + label.qr.size" role="img" [attr.aria-label]="label.address" shape-rendering="crispEdges"><path [attr.d]="label.qr.path" /></svg>
            <div><strong>{{ label.name }}</strong>@if (label.number) { <span class="number">{{ label.number }}</span> }</div>
          </div>
        }
      </div>
    }
  `,
  styles: `
    .choice { display: flex; flex-wrap: wrap; gap: 0.5rem 1.25rem; margin-bottom: 1.5rem; }
    .choice label:not(.field) { display: inline-flex; align-items: center; gap: 0.4rem; }
    .labels { display: flex; flex-wrap: wrap; gap: 4mm; }
    /* always black on white: it is paper, and readers need it */
    .label { display: flex; align-items: center; gap: 2mm; box-sizing: border-box; width: 60mm; height: 30mm; padding: 1mm 2mm 1mm 1mm; overflow: hidden;
      border: 1px dashed #999; background: #fff; color: #000; break-inside: avoid; }
    .label svg { flex: none; width: 27mm; height: 27mm; fill: #000; }
    .label div { min-width: 0; font-size: 10pt; line-height: 1.2; overflow-wrap: anywhere; }
    .label strong { display: -webkit-box; -webkit-line-clamp: 4; -webkit-box-orient: vertical; overflow: hidden; }
    .number { display: block; margin-top: 1mm; font-size: 16pt; font-weight: 700; }
    @media print { .no-print { display: none; } .labels { display: grid; grid-template-columns: repeat(auto-fill, minmax(54mm, 1fr)); gap: 2mm; } .label { width: auto; } .label div { font-size: 8.5pt; } }
  `,
})
export class LabelsPage {
  readonly id = input.required<string>();

  private readonly service = inject(EquipmentService);
  protected readonly t = t;
  protected readonly item = resource({ params: () => this.id(), loader: ({ params }) => this.service.one(params) });
  protected readonly copies = signal(1);
  /** the pieces whose label is not to be printed */
  protected readonly left = signal<number[]>([]);

  protected readonly labels = computed(() => {
    if (!this.item.hasValue()) return [];
    const { name, labelled, pieces } = this.item.value();
    const address = `${location.origin}/equipment/${this.id()}`;
    if (!labelled) {
      const one = { name, number: null, address, qr: qrPath(address) };
      return Array.from({ length: this.copies() }, () => one);
    }
    return (pieces ?? []).filter(p => !this.left().includes(p.number)).map(p => {
      const its = `${address}?piece=${p.number}`;
      return { name, number: p.number, address: its, qr: qrPath(its) };
    });
  });

  protected count(typed: string) {
    this.copies.set(Math.min(200, Math.max(1, Math.trunc(Number(typed)) || 1)));
  }

  protected toggle(n: number) {
    this.left.update(all => (all.includes(n) ? all.filter(x => x !== n) : [...all, n]));
  }

  protected print() {
    window.print();
  }
}
