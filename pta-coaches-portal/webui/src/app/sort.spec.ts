import { Component, computed } from '@angular/core';
import { TestBed } from '@angular/core/testing';

import { SortHeader, Sorting } from './sort';

interface Row { name: string; n: number | null; on?: string }

const rows: Row[] = [
  { name: 'élodie', n: 10 },
  { name: 'Zoé', n: null },
  { name: 'adam', n: 2 },
  { name: 'Room 10', n: 1 },
  { name: 'Room 9', n: 3 },
];

describe('Sorting', () => {
  beforeEach(() => sessionStorage.clear());

  it('sorts text by its alphabet, numbers inside it by value, and turns round on a second click', () => {
    const s = new Sorting<Row>('test', { name: (r) => r.name, n: (r) => r.n });
    expect(s.sort(rows).map((r) => r.name)).toEqual(rows.map((r) => r.name));
    s.toggle('name');
    expect(s.sort(rows).map((r) => r.name)).toEqual(['adam', 'élodie', 'Room 9', 'Room 10', 'Zoé']);
    expect(s.aria('name')).toBe('ascending');
    s.toggle('name');
    expect(s.sort(rows).map((r) => r.name)).toEqual(['Zoé', 'Room 10', 'Room 9', 'élodie', 'adam']);
    expect(s.aria('name')).toBe('descending');
    expect(s.aria('n')).toBe('none');
  });

  it('puts empty values last, either way', () => {
    const s = new Sorting<Row>('test', { n: (r) => r.n }, { column: 'n' });
    expect(s.sort(rows).map((r) => r.n)).toEqual([1, 2, 3, 10, null]);
    s.toggle('n');
    expect(s.sort(rows).map((r) => r.n)).toEqual([10, 3, 2, 1, null]);
  });

  it('keeps the order for the tab, under the table name', () => {
    new Sorting<Row>('kept', { name: (r) => r.name, n: (r) => r.n }).toggle('n');
    const again = new Sorting<Row>('kept', { name: (r) => r.name, n: (r) => r.n }, { column: 'name' });
    expect(again.column()).toBe('n');
    expect(new Sorting<Row>('other', { name: (r) => r.name }, { column: 'name' }).column()).toBe('name');
  });
});

@Component({
  imports: [SortHeader],
  template: `<table class="list"><thead><tr>
    <th ptaSort="name" [sorting]="sorting">Name</th><th ptaSort="n" [sorting]="sorting">N</th>
  </tr></thead><tbody>@for (r of sorted(); track r.name) { <tr><td>{{ r.name }}</td></tr> }</tbody></table>`,
})
class Host {
  readonly sorting = new Sorting<Row>('host', { name: (r) => r.name, n: (r) => r.n }, { column: 'name' });
  readonly sorted = computed(() => this.sorting.sort(rows));
}

describe('SortHeader', () => {
  beforeEach(() => sessionStorage.clear());

  it('sorts the table when its header is clicked, and says so to assistive technology', async () => {
    const fixture = TestBed.createComponent(Host);
    fixture.detectChanges();
    const page = fixture.nativeElement as HTMLElement;
    const names = () => [...page.querySelectorAll('tbody td')].map((td) => td.textContent);
    const [name, n] = [...page.querySelectorAll('th')];
    expect(name.getAttribute('aria-sort')).toBe('ascending');
    expect(n.getAttribute('aria-sort')).toBe('none');
    expect(names()[0]).toBe('adam');

    n.querySelector('button')!.click();
    fixture.detectChanges();
    await fixture.whenStable();
    expect(names()).toEqual(['Room 10', 'adam', 'Room 9', 'élodie', 'Zoé']);
    expect(n.getAttribute('aria-sort')).toBe('ascending');
    expect(name.getAttribute('aria-sort')).toBe('none');
    expect(n.textContent?.trim()).toBe('N');

    n.querySelector('button')!.click();
    fixture.detectChanges();
    await fixture.whenStable();
    expect(names()[0]).toBe('élodie');
    expect(n.getAttribute('aria-sort')).toBe('descending');
  });
});
