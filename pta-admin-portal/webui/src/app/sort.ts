import { Component, computed, input, signal } from '@angular/core';

import { locale } from './i18n/i18n';

/** What a column sorts on: text (by the language's alphabet, numbers inside it by value), a number, a date or a flag. */
export type SortValue = string | number | boolean | Date | null | undefined;
export type SortDirection = 'ascending' | 'descending';

/**
 * A table's order: the column chosen last, up or down; a second click on it turns the order round. Kept for the tab's
 * life under the table's name, so that coming back to the page finds it as it was left. Empty values go last either way.
 */
export class Sorting<T> {
  private readonly state = signal<{ column: string | null; direction: SortDirection }>({ column: null, direction: 'ascending' });
  readonly column = computed(() => this.state().column);
  readonly direction = computed(() => this.state().direction);

  constructor(
    private readonly name: string,
    private readonly by: Record<string, (row: T) => SortValue>,
    initial?: { column: string; direction?: SortDirection },
  ) {
    const kept = Sorting.read(name);
    if (kept && kept.column in by) this.state.set(kept);
    else if (initial) this.state.set({ column: initial.column, direction: initial.direction ?? 'ascending' });
  }

  /** The column clicked: sorted up, or the other way round when it already is the one. */
  toggle(column: string): void {
    const { column: now, direction } = this.state();
    const next = { column, direction: now === column && direction === 'ascending' ? 'descending' : 'ascending' } as const;
    this.state.set(next);
    try {
      sessionStorage.setItem(`pta.sort.${this.name}`, JSON.stringify(next));
    } catch {
      // no storage (private mode): the order lasts as long as the page
    }
  }

  /** `aria-sort` of the column's header. */
  aria(column: string): SortDirection | 'none' {
    return this.state().column === column ? this.state().direction : 'none';
  }

  /** The rows in this order, as a new list; as they came when no column is chosen. */
  sort<R extends T>(rows: readonly R[]): R[] {
    const { column, direction } = this.state();
    const key = column ? this.by[column] : undefined;
    if (!key) return [...rows];
    const collator = new Intl.Collator(locale(), { numeric: true, sensitivity: 'base' });
    const sign = direction === 'ascending' ? 1 : -1;
    return rows
      .map((row) => ({ row, value: comparable(key(row)) }))
      .sort((a, b) => {
        if (a.value === null || b.value === null) return a.value === b.value ? 0 : a.value === null ? 1 : -1;
        const c = typeof a.value === 'string' && typeof b.value === 'string'
          ? collator.compare(a.value, b.value)
          : Number(a.value) - Number(b.value);
        return sign * c;
      })
      .map((x) => x.row);
  }

  private static read(name: string): { column: string; direction: SortDirection } | null {
    try {
      const kept = JSON.parse(sessionStorage.getItem(`pta.sort.${name}`) ?? 'null');
      return kept && typeof kept.column === 'string' && (kept.direction === 'ascending' || kept.direction === 'descending')
        ? kept
        : null;
    } catch {
      return null;
    }
  }
}

function comparable(value: SortValue): string | number | null {
  if (value === null || value === undefined || value === '') return null;
  if (value instanceof Date) return Number.isNaN(value.getTime()) ? null : value.getTime();
  if (typeof value === 'boolean') return value ? 1 : 0;
  if (typeof value === 'number') return Number.isNaN(value) ? null : value;
  return value;
}

/** A header that sorts its table: `<th ptaSort="name" [sorting]="sorting">Name</th>`. */
@Component({
  selector: 'th[ptaSort]',
  // its ▲ ▼ ↕ drawn by the style sheet from aria-sort, out of the header's text
  template: `<button type="button" class="sort" (click)="sorting().toggle(ptaSort())"><ng-content /></button>`,
  host: { '[attr.aria-sort]': 'sorting().aria(ptaSort())' },
})
export class SortHeader {
  readonly ptaSort = input.required<string>();
  readonly sorting = input.required<Sorting<any>>();
}
