import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';

import { ptaRequestHeader } from '../api';
import { addDays, today } from '../sessions/calendar';
import { EquipmentItemPage } from './equipment-item-page';
import { EquipmentPage } from './equipment-page';
import { LabelsPage } from './labels-page';
import { NeedsPage } from './needs-page';
import { ReportsPage } from './reports-page';

const settle = async () => { for (let i = 0; i < 5; i++) await new Promise(r => setTimeout(r)); };
const venues = [{ id: 'v1', name: 'Studio' }, { id: 'v2', name: 'Park' }];
const mats = { id: 'e1', name: 'Mats', note: 'Blue', archived: false, stock: [
  { venue: 'v1', health: 'GOOD', quantity: 9 }, { venue: 'v1', health: 'TO_REPAIR', quantity: 1 }, { health: 'GOOD', quantity: 2 }] };

describe('Equipment', () => {
  let http: HttpTestingController;
  let owner = false;
  const me = () => http.expectOne('/api/me').flush({ name: 'x', staff: true, owner, business: { id: 'l', name: 'Luisa', currency: 'CHF' } });
  beforeEach(() => {
    sessionStorage.clear();
    owner = false;
    TestBed.configureTestingModule({ providers: [provideRouter([]), provideHttpClient(withInterceptors([ptaRequestHeader])), provideHttpClientTesting()] });
    http = TestBed.inject(HttpTestingController);
  });
  afterEach(() => http.verify());

  describe('list', () => {
    async function render(list: object[], shortages: object[] = [], reports: object[] = []) {
      const fixture = TestBed.createComponent(EquipmentPage);
      const step = async () => { await settle(); fixture.detectChanges(); };
      fixture.detectChanges();
      me();
      http.expectOne('/api/equipment').flush(list);
      http.expectOne('/api/equipment-shortages').flush(shortages);
      http.expectOne('/api/equipment-reports').flush(reports);
      http.expectOne('/api/venues').flush(venues);
      await step();
      return { step, page: fixture.nativeElement as HTMLElement };
    }

    it('says how many, in what condition and where; the archived ones when asked', async () => {
      const { step, page } = await render([mats, { ...mats, id: 'e2', name: 'Old ropes', archived: true, stock: [] }]);
      const row = page.querySelector('[data-equipment=e1]')!;
      expect([...row.querySelectorAll('td')].map(c => c.textContent!.trim().replace(/\s+/g, ' ')))
        .toEqual(['MatsBlue', '12', 'Good: 11To repair: 1', 'Studio: 10 · No fixed place: 2']);
      expect(page.querySelector('[data-equipment=e2]')).toBeNull();
      page.querySelector<HTMLButtonElement>('[aria-pressed]')!.click();
      await step();
      expect(page.querySelector('[data-equipment=e2]')?.textContent).toContain('Archived');
    });

    it('tells the worst shortage to come, and how many reports are open', async () => {
      const short = (day: string, missing: number) => ({ session: day, equipment: 'e1', name: 'Mats', day, missing });
      const { page } = await render([mats], [short('2026-12-28', 1), short('2026-12-30', 4), short('2026-12-31', 2)], [{ id: 'r' }, { id: 's' }]);
      expect(page.querySelector('[data-equipment=e1]')?.textContent).toMatch(/4 short on .*30/);
      expect(page.querySelector('a[href="/equipment/reports"]')?.textContent?.trim()).toBe('Reports (2)');
    });

    it('tells which are to be maintained soon', async () => {
      const { page } = await render([{ ...mats, maintenanceDue: addDays(today(), 30) }, { ...mats, id: 'e2', name: 'Bikes', maintenanceDue: addDays(today(), 31) }]);
      expect(page.querySelector('[data-equipment=e1]')?.textContent).toContain('Maintenance due on');
      expect(page.querySelector('[data-equipment=e2]')?.textContent).not.toContain('Maintenance');
    });

    it('goes to the one added, to count it', async () => {
      const { step, page } = await render([]);
      const go = vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
      page.querySelector<HTMLButtonElement>('.page-head button')!.click();
      await step();
      page.querySelector<HTMLInputElement>('[name=name]')!.value = ' Mats ';
      page.querySelector('form')!.dispatchEvent(new Event('submit'));
      const call = http.expectOne(r => r.method === 'POST');
      expect(call.request.body).toEqual({ name: 'Mats', note: '' });
      call.flush({ id: 'e9' });
      await step();
      expect(go).toHaveBeenCalledWith(['/equipment', 'e9']);
    });
  });

  describe('one', () => {
    const line = { id: 'l', at: '', day: '2026-12-01', quantity: 2, health: 'GOOD', by: 'Dana', venueName: 'Studio' };
    async function render(item: object, usage: object = { sessions: 0, pieces: 0, byHand: 0, venues: [], classes: [] }) {
      const fixture = TestBed.createComponent(EquipmentItemPage);
      fixture.componentRef.setInput('id', 'e1');
      const step = async () => { await settle(); fixture.detectChanges(); };
      const load = async (it: object) => {
        await step();
        http.expectOne(r => r.url === '/api/equipment/e1').flush(it);
        await step();
      };
      fixture.detectChanges();
      me();
      http.expectOne('/api/venues').flush(venues);
      http.expectOne(r => r.url === '/api/equipment/e1/usage').flush(usage);
      await load(item);
      const page = fixture.nativeElement as HTMLElement;
      const set = async (name: string, value: string) => {
        const field = page.querySelector<HTMLInputElement>(`[data-change] [name=${name}]`)!;
        field.value = value;
        field.dispatchEvent(new Event(field.tagName === 'SELECT' ? 'change' : 'input'));
        await step();
      };
      const submit = async () => { page.querySelector('[data-change]')!.dispatchEvent(new Event('submit')); await step(); };
      return { step, load, page, set, submit };
    }

    it('counts it by place and condition, with a total', async () => {
      const { page } = await render({ ...mats, entries: [] });
      expect([...page.querySelectorAll('[data-counts] tbody tr')].map(r => [...r.querySelectorAll('td')].map(c => c.textContent)))
        .toEqual([['Studio', '9', '–', '1', '10'], ['No fixed place', '2', '–', '–', '2'], ['Total', '11', '–', '1', '12']]);
    });

    it('tells how often and where it was used', async () => {
      const { step, page } = await render({ ...mats, entries: [{ ...line, kind: 'USED', health: null, by: null, session: 's', title: 'Yoga' }] },
        { sessions: 1, pieces: 12, byHand: 2, venues: [{ id: 'v1', name: 'Studio', sessions: 1, pieces: 9 }, { sessions: 0, pieces: 3 }], classes: [{ id: 'a', name: 'Yoga', sessions: 1, pieces: 9 }] });
      expect(page.textContent).toContain('1 session · 12 pieces used · 2 uses noted by hand');
      expect([...page.querySelectorAll('[data-usage] tbody tr')].map(r => [...r.querySelectorAll('td')].map(c => c.textContent)))
        .toEqual([['Studio', '1', '9'], ['Elsewhere', '0', '3'], ['Yoga', '1', '9']]);
      expect(page.querySelector('[data-history]')?.textContent).toContain('Used: 2 (Yoga)');
      expect(page.querySelector('[data-history]')?.textContent).toContain('From the session');
      const period = page.querySelector<HTMLSelectElement>('[name=period]')!;
      period.value = '365';
      period.dispatchEvent(new Event('change'));
      await step();
      const asked = http.expectOne(r => r.url === '/api/equipment/e1/usage');
      expect([asked.request.params.get('from'), asked.request.params.get('to')]).toEqual([addDays(today(), -364), today()]);
    });

    it('tells its history in words', async () => {
      const { page } = await render({ ...mats, entries: [
        { ...line, id: 'a', kind: 'USED', health: null, note: 'Open day' }, { ...line, id: 'b', kind: 'COUNTED', before: 3 },
        { ...line, id: 'c', kind: 'MOVED', by: null }, { ...line, id: 'd', kind: 'HEALTH', toHealth: 'WORN' },
        { ...line, id: 'e', kind: 'REMOVED', reason: 'LOST' }, { ...line, id: 'f', kind: 'ADDED', venueName: null }] });
      const cells = [...page.querySelectorAll('[data-history] tbody tr')].map(r => [...r.querySelectorAll('td')].slice(1).map(c => c.textContent!.trim().replace(/\s+/g, ' ')));
      expect(cells).toEqual([['Used: 2 Open day', 'Studio', 'Dana'], ['Counted again: 2 (Good; 3 before)', 'Studio', 'Dana'],
        ['Moved: 2 (Good)', 'Studio → No fixed place', 'Venue removed'], ['Change of condition: 2 (Good → Worn)', 'Studio', 'Dana'],
        ['Taken off: 2 (Good; lost)', 'Studio', 'Dana'], ['Added: 2 (Good)', 'No fixed place', 'Dana']]);
    });

    it('sends each change with what it needs only', async () => {
      const { load, page, set, submit } = await render({ ...mats, entries: [] });
      const none = { toVenue: null, toHealth: null, reason: null, day: null, note: null };
      const send = async (quantity: string) => {
        await set('quantity', quantity);
        await submit();
        const call = http.expectOne(r => r.method === 'POST');
        call.flush({ ...mats });
        await load({ ...mats, entries: [] });
        http.match(r => r.url.endsWith('/usage')).forEach(r => r.flush({ sessions: 0, pieces: 0, venues: [], classes: [] }));
        return call.request.body;
      };
      await set('venue', 'v1');
      expect(await send('3')).toEqual({ ...none, kind: 'ADDED', quantity: 3, venue: 'v1', health: 'GOOD', bought: today() });
      expect(page.querySelector('[role=status]')?.textContent).toBe('Saved.');
      expect(page.querySelector<HTMLInputElement>('[name=quantity]')!.value).toBe('');
      await set('kind', 'COUNTED');
      expect(await send('0')).toEqual({ ...none, kind: 'COUNTED', quantity: 0, venue: 'v1', health: 'GOOD' });
      await set('kind', 'HEALTH');
      expect(await send('1')).toEqual({ ...none, kind: 'HEALTH', quantity: 1, venue: 'v1', health: 'GOOD', toHealth: 'TO_REPAIR' });
      await set('kind', 'MOVED');
      expect(await send('1')).toEqual({ ...none, kind: 'MOVED', quantity: 1, venue: 'v1', health: 'GOOD' });
      await set('kind', 'REMOVED');
      await set('reason', 'SOLD');
      expect(await send('1')).toEqual({ ...none, kind: 'REMOVED', quantity: 1, venue: 'v1', health: 'GOOD', reason: 'SOLD' });
      await set('kind', 'USED');
      await set('note', ' Open day ');
      expect(await send('2')).toEqual({ ...none, kind: 'USED', quantity: 2, venue: 'v1', health: null, day: today(), note: 'Open day' });
    });

    it('says what is wrong before sending, and what the service refuses, in the language', async () => {
      const { page, set, submit } = await render({ ...mats, entries: [] });
      const alert = () => page.querySelector('[role=alert]')?.textContent;
      for (const wrong of ['', '0', '1.5']) {
        await set('quantity', wrong);
        await submit();
        expect(alert()).toBe('Enter a whole number.');
      }
      await set('quantity', '1');
      await set('kind', 'MOVED');
      await submit();
      expect(alert()).toContain('Both are the same');
      await set('kind', 'REMOVED');
      await submit();
      http.expectOne(r => r.method === 'POST').flush({ code: 'NotEnoughEquipment', detail: 'x' }, { status: 409, statusText: 'x' });
      await settle();
      await set('note', 'kept');
      expect(alert()).toContain('not so many');
      expect(page.querySelector<HTMLInputElement>('[name=quantity]')!.value).toBe('1');
    });

    const numbered = { ...mats, labelled: true, stock: [{ venue: 'v1', health: 'GOOD', quantity: 2 }, { health: 'GOOD', quantity: 1 }],
      pieces: [{ number: 1, venue: 'v1', health: 'GOOD' }, { number: 2, venue: 'v1', health: 'GOOD' }, { number: 4, health: 'GOOD' }], entries: [] };

    it('asks which pieces when each has a number', async () => {
      const { step, page, set, submit } = await render(numbered);
      const kinds = [...page.querySelectorAll('[data-change] [name=kind] option')].map(o => o.getAttribute('value'));
      expect(kinds).not.toContain('COUNTED');
      expect(kinds).not.toContain('MAINTAINED');
      await set('kind', 'REMOVED');
      expect(page.querySelector('[data-change] [name=quantity]')).toBeNull();
      await submit();
      expect(page.querySelector('[role=alert]')?.textContent).toBe('Choose at least one.');
      const offered = () => [...page.querySelectorAll<HTMLInputElement>('[name=piece]')];
      expect(offered().map(o => o.value)).toEqual(['4']);
      await set('venue', 'v1');
      expect(offered().map(o => o.value)).toEqual(['1', '2']);
      offered()[1].click();
      await step();
      await submit();
      const call = http.expectOne(r => r.method === 'POST');
      expect(call.request.body).toMatchObject({ kind: 'REMOVED', venue: 'v1', health: 'GOOD', quantity: 1, pieces: [2], reason: 'BROKEN' });
    });

    it('shows the piece whose label was read, with its own history', async () => {
      const fixture = TestBed.createComponent(EquipmentItemPage);
      fixture.componentRef.setInput('id', 'e1');
      fixture.componentRef.setInput('piece', '2');
      fixture.detectChanges();
      me();
      http.expectOne('/api/venues').flush(venues);
      http.expectOne(r => r.url.endsWith('/usage')).flush({ pieces: 0, venues: [], classes: [] });
      const asked = http.expectOne(r => r.url === '/api/equipment/e1');
      expect(asked.request.params.get('piece')).toBe('2');
      asked.flush({ ...numbered, entries: [{ ...line, kind: 'MOVED', pieces: [2], quantity: 1 }] });
      await settle();
      fixture.detectChanges();
      const page = fixture.nativeElement as HTMLElement;
      expect(page.querySelector('[data-pieces] [aria-current]')?.textContent).toContain('No. 2');
      expect(page.textContent).toContain('History of no. 2');
      expect(page.querySelector('[data-history]')?.textContent).toContain('Moved: 1 [No. 2] (Good)');
      fixture.componentRef.setInput('piece', '3');
      fixture.detectChanges();
      http.expectOne(r => r.url === '/api/equipment/e1').flush(numbered);
      await settle();
      fixture.detectChanges();
      expect(page.textContent).toContain('No. 3 is no longer there');
    });

    it('is described with its labels and maintenance; without prices for the staff', async () => {
      const { step, page } = await render({ ...mats, maintenanceMonths: 6, maintenanceDue: '2020-01-01', entries: [{ ...line, kind: 'MAINTAINED', health: null }] });
      expect(page.querySelector('pta-equipment-maintenance .is-caution')?.textContent).toMatch(/late since .*2020/);
      expect(page.querySelector('pta-equipment-prices')).toBeNull();
      expect(page.querySelector('[name=price]')).toBeNull();
      page.querySelector<HTMLButtonElement>('[data-edit]')!.click();
      await step();
      const form = page.querySelector('[data-describe]')!;
      form.querySelector<HTMLInputElement>('[name=labelled]')!.checked = true;
      form.querySelector<HTMLInputElement>('[name=months]')!.value = '';
      form.dispatchEvent(new Event('submit'));
      expect(http.expectOne(r => r.method === 'PUT').request.body).toEqual({ name: 'Mats', note: 'Blue', archived: false, labelled: true, maintenanceMonths: 0 });
    });

    it('is noted as maintained', async () => {
      const { step, load, page } = await render({ ...mats, entries: [] });
      page.querySelector<HTMLButtonElement>('pta-equipment-maintenance button')!.click();
      await step();
      expect(page.querySelector('[name=cost]')).toBeNull();
      page.querySelector('pta-equipment-maintenance form')!.dispatchEvent(new Event('submit'));
      const call = http.expectOne('/api/equipment/e1/maintenance');
      expect(call.request.body).toEqual({ day: today(), note: null });
      call.flush({});
      await load({ ...mats, entries: [] });
      expect(page.querySelector('[role=status]')?.textContent).toBe('Saved.');
    });

    it('tells the owner what it cost and is worth, and takes prices', async () => {
      owner = true;
      const owned = { ...mats, lifeYears: 5, unknown: 2, purchases: [{ id: 'p1', bought: '2025-01-01', price: 20, quantity: 10, left: 10 }], entries: [] };
      const { step, page, set, submit } = await render(owned);
      const worth = async () => {
        http.match(r => r.url === '/api/equipment-value').forEach(r => r.flush([{ equipment: 'e1', paid: 200, value: r.request.params.get('on') === today() ? 160 : 120, unpriced: 2 }, { equipment: 'other', paid: 9, value: 9, unpriced: 9 }]));
        await step();
      };
      await worth();
      expect([...page.querySelectorAll('[data-worth] dd')].map(d => d.textContent!.replace(/\s/g, ' '))).toEqual(today().endsWith('12-31') ? ['CHF 200.00', 'CHF 160.00', 'CHF 160.00'] : ['CHF 200.00', 'CHF 160.00', 'CHF 120.00']);
      expect(page.textContent).toContain('2 pieces without a price');
      expect([...page.querySelectorAll('[data-purchases] tbody tr')].map(r => r.querySelector('td')!.textContent)).toEqual(['Not told', '1 Jan 2025']);
      // those of no known purchase first
      page.querySelector<HTMLButtonElement>('[data-purchases] button')!.click();
      await step();
      const form = page.querySelector('pta-equipment-prices form')!;
      const price = form.querySelector<HTMLInputElement>('[name=price]')!;
      const type = (value: string) => { price.value = value; price.dispatchEvent(new Event('input')); form.dispatchEvent(new Event('submit')); };
      type('12.345');
      await step();
      expect(page.querySelector('pta-equipment-prices [role=alert]')?.textContent).toContain('Enter an amount');
      type('12,50');
      const told = http.expectOne('/api/equipment/e1/purchases');
      expect(told.request.body).toEqual({ bought: today(), price: 12.5, quantity: 2 });
      told.flush({}, { status: 500, statusText: 'x' });
      await step();
      await set('quantity', '1');
      await set('price', '30');
      await submit();
      expect(http.expectOne(r => r.method === 'POST').request.body).toMatchObject({ kind: 'ADDED', quantity: 1, price: 30, bought: today() });
    });

    it('is archived once it has a history, removed before', async () => {
      const { step, load, page } = await render({ ...mats, entries: [{ ...line, kind: 'ADDED' }] });
      const open = async () => { page.querySelector<HTMLButtonElement>('[data-edit]')!.click(); await step(); };
      await open();
      expect(page.querySelector('[data-remove]')).toBeNull();
      page.querySelector<HTMLButtonElement>('[data-archive]')!.click();
      const call = http.expectOne(r => r.method === 'PUT');
      expect(call.request.body).toEqual({ name: 'Mats', note: 'Blue', archived: true });
      call.flush({});
      await load({ ...mats, archived: true, entries: [] });
      expect(page.querySelector('h1')?.textContent).toContain('Archived');
      await open();
      const go = vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
      page.querySelector<HTMLButtonElement>('[data-remove]')!.click();
      http.expectOne(r => r.method === 'DELETE').flush(null);
      await step();
      expect(go).toHaveBeenCalledWith(['/equipment']);
    });
  });

  const enter = (page: Element, name: string, value: string, at = 0) => {
    const field = page.querySelectorAll<HTMLInputElement>(`[name=${name}]`)[at];
    field.value = value;
    field.dispatchEvent(new Event(field.tagName === 'SELECT' ? 'change' : 'input'));
  };

  it('is what the classes need, class by class', async () => {
    const fixture = TestBed.createComponent(NeedsPage);
    const step = async () => { await settle(); fixture.detectChanges(); };
    fixture.detectChanges();
    // the sessions' service asks for its own lists too
    http.match(r => ['/api/instructors', '/api/venues'].includes(r.url)).forEach(r => r.flush([]));
    http.expectOne(r => r.url === '/api/articles').flush([{ id: 'yoga', name: 'Yoga' }, { id: 'hiit', name: 'HIIT' }]);
    http.expectOne('/api/equipment').flush([mats, { ...mats, id: 'e2', name: 'Bands' }, { ...mats, id: 'e3', name: 'Old', archived: true }]);
    http.expectOne('/api/equipment-needs').flush([{ article: 'yoga', needs: [{ equipment: 'e1', quantity: 1, per: 'PARTICIPANT' }, { equipment: 'gone', quantity: 1, per: 'SESSION' }] }]);
    await step();
    const page = fixture.nativeElement as HTMLElement;
    const yoga = page.querySelector('[data-class=yoga]')!;
    expect(yoga.textContent).toContain('Mats: 1 per participant');
    expect(page.querySelector('[data-class=hiit]')!.textContent).toContain('Needs nothing.');
    yoga.querySelector('button')!.click();
    await step();
    expect([...yoga.querySelectorAll('[name=equipment]')].map(s => [...s.querySelectorAll('option')].map(o => o.textContent))).toEqual([['Choose…', 'Mats', 'Bands']]);
    yoga.querySelector<HTMLButtonElement>('[data-add]')!.click();
    await step();
    enter(yoga, 'equipment', 'e1', 1);
    await step();
    yoga.querySelector('form')!.dispatchEvent(new Event('submit'));
    await step();
    expect(page.querySelector('[role=alert]')?.textContent).toContain('twice');
    enter(yoga, 'equipment', 'e2', 1);
    enter(yoga, 'quantity', '3', 1);
    enter(yoga, 'per', 'SESSION', 1);
    await step();
    yoga.querySelector('form')!.dispatchEvent(new Event('submit'));
    const call = http.expectOne(r => r.method === 'PUT');
    expect(call.request.url).toBe('/api/equipment-needs/yoga');
    const needs = [{ equipment: 'e1', quantity: 1, per: 'PARTICIPANT' }, { equipment: 'e2', quantity: 3, per: 'SESSION' }];
    expect(call.request.body).toEqual({ needs });
    call.flush({ article: 'yoga', needs });
    await step();
    expect(yoga.textContent).toContain('Bands: 3 per session');
  });

  describe('labels', () => {
    async function render(item: object) {
      const fixture = TestBed.createComponent(LabelsPage);
      fixture.componentRef.setInput('id', 'e1');
      const step = async () => { await settle(); fixture.detectChanges(); };
      fixture.detectChanges();
      http.expectOne('/api/equipment/e1').flush(item);
      await step();
      const page = fixture.nativeElement as HTMLElement;
      const labels = () => [...page.querySelectorAll('.label')].map(l => [l.querySelector('svg')!.getAttribute('aria-label'), l.textContent!.trim()]);
      return { step, page, labels };
    }

    it('are one for the kind, as many times as wanted', async () => {
      const { step, page, labels } = await render({ ...mats, entries: [] });
      expect(labels()).toEqual([[`${location.origin}/equipment/e1`, 'Mats']]);
      enter(page, 'copies', '3');
      await step();
      expect(labels()).toHaveLength(3);
      const print = vi.spyOn(window, 'print').mockImplementation(() => {});
      page.querySelector('button')!.click();
      expect(print).toHaveBeenCalled();
    });

    it('are one for each piece when each has a number', async () => {
      const { step, page, labels } = await render({ ...mats, labelled: true, entries: [], pieces: [{ number: 1, health: 'GOOD' }, { number: 3, health: 'GOOD' }] });
      expect(labels()).toEqual([[`${location.origin}/equipment/e1?piece=1`, 'Mats1'], [`${location.origin}/equipment/e1?piece=3`, 'Mats3']]);
      page.querySelector<HTMLInputElement>('[name=piece]')!.click();
      await step();
      expect(labels()).toHaveLength(1);
    });
  });

  describe('reports', () => {
    const report = { id: 'r1', equipment: 'e1', title: 'Yoga', day: '2026-12-20', venue: 'v1', venueName: 'Studio', problem: 'DAMAGED', quantity: 2, note: 'Torn', by: 'Léa' };
    let kinds: object[] = [mats];
    beforeEach(() => { kinds = [mats]; });
    async function render(...reports: object[]) {
      const fixture = TestBed.createComponent(ReportsPage);
      const step = async () => { await settle(); fixture.detectChanges(); };
      fixture.detectChanges();
      http.expectOne('/api/equipment-reports').flush(reports);
      http.expectOne('/api/equipment').flush(kinds);
      http.expectOne('/api/venues').flush(venues);
      await step();
      const page = fixture.nativeElement as HTMLElement;
      const open = async (id: string) => { page.querySelector<HTMLButtonElement>(`[data-report=${id}] button`)!.click(); await step(); };
      const submit = async () => { page.querySelector('form')!.dispatchEvent(new Event('submit')); await step(); };
      return { step, page, open, submit };
    }

    it('are settled as they say, unless the staff say otherwise', async () => {
      const { step, page, open, submit } = await render(report, { ...report, id: 'r2', problem: 'MISSING', quantity: 1, note: null, venue: 'gone' });
      expect(page.querySelector('[data-report=r1]')!.textContent).toMatch(/Mats.*Damaged: 2.*Torn.*Yoga.*Studio · Léa/s);
      await open('r1');
      await submit();
      const first = http.expectOne('/api/equipment-reports/r1/settlement');
      expect(first.request.body).toEqual({ change: { kind: 'HEALTH', quantity: 2, venue: 'v1', health: 'GOOD', note: 'Torn', toHealth: 'TO_REPAIR', reason: null } });
      first.flush({ code: 'NotEnoughEquipment' }, { status: 409, statusText: 'x' });
      await step();
      expect(page.querySelector('[role=alert]')?.textContent).toContain('not so many');
      await open('r2');
      await submit();
      const second = http.expectOne('/api/equipment-reports/r2/settlement');
      expect(second.request.body).toEqual({ change: { kind: 'REMOVED', quantity: 1, venue: null, health: 'GOOD', note: null, toHealth: null, reason: 'LOST' } });
      second.flush({});
      await step();
      http.expectOne('/api/equipment-reports').flush([]);
      http.expectOne('/api/equipment').flush(kinds);
      await step();
      expect(page.querySelector('.empty')?.textContent).toBe('Nothing to settle.');
    });

    it('ask which piece when each has a number', async () => {
      kinds = [{ ...mats, labelled: true, pieces: [{ number: 1, venue: 'v1', health: 'GOOD' }, { number: 2, health: 'GOOD' }] }];
      const { step, page, open, submit } = await render(report);
      await open('r1');
      expect(page.querySelector('[name=quantity]')).toBeNull();
      await submit();
      expect(page.querySelector('[role=alert]')?.textContent).toBe('Choose at least one.');
      page.querySelector<HTMLInputElement>('[name=piece]')!.click();
      await step();
      await submit();
      expect(http.expectOne('/api/equipment-reports/r1/settlement').request.body.change).toMatchObject({ kind: 'HEALTH', quantity: 1, venue: 'v1', pieces: [1] });
    });

    it('may be about nothing', async () => {
      const { step, page, open, submit } = await render(report);
      await open('r1');
      enter(page, 'outcome', 'NOTHING');
      await step();
      expect(page.querySelector('[name=quantity]')).toBeNull();
      await submit();
      const call = http.expectOne('/api/equipment-reports/r1/settlement');
      expect(call.request.body).toEqual({ change: null });
      call.flush({});
      await step();
      http.expectOne('/api/equipment-reports').flush([]);
      http.expectOne('/api/equipment').flush(kinds);
    });
  });
});
