import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';

import { ptaRequestHeader } from '../api';
import { today } from '../sessions/calendar';
import { EquipmentItemPage } from './equipment-item-page';
import { EquipmentPage } from './equipment-page';

const settle = async () => { for (let i = 0; i < 5; i++) await new Promise(r => setTimeout(r)); };
const venues = [{ id: 'v1', name: 'Studio' }, { id: 'v2', name: 'Park' }];
const mats = { id: 'e1', name: 'Mats', note: 'Blue', archived: false, stock: [
  { venue: 'v1', health: 'GOOD', quantity: 9 }, { venue: 'v1', health: 'TO_REPAIR', quantity: 1 }, { health: 'GOOD', quantity: 2 }] };

describe('Equipment', () => {
  let http: HttpTestingController;
  beforeEach(() => {
    sessionStorage.clear();
    TestBed.configureTestingModule({ providers: [provideRouter([]), provideHttpClient(withInterceptors([ptaRequestHeader])), provideHttpClientTesting()] });
    http = TestBed.inject(HttpTestingController);
  });
  afterEach(() => http.verify());

  describe('list', () => {
    async function render(list: object[]) {
      const fixture = TestBed.createComponent(EquipmentPage);
      const step = async () => { await settle(); fixture.detectChanges(); };
      fixture.detectChanges();
      http.expectOne('/api/equipment').flush(list);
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
    async function render(item: object) {
      const fixture = TestBed.createComponent(EquipmentItemPage);
      fixture.componentRef.setInput('id', 'e1');
      const step = async () => { await settle(); fixture.detectChanges(); };
      const load = async (it: object) => {
        await step();
        http.expectOne('/api/equipment/e1').flush(it);
        await step();
      };
      fixture.detectChanges();
      http.expectOne('/api/venues').flush(venues);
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
        return call.request.body;
      };
      await set('venue', 'v1');
      expect(await send('3')).toEqual({ ...none, kind: 'ADDED', quantity: 3, venue: 'v1', health: 'GOOD' });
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

    it('is archived once it has a history, removed before', async () => {
      const { step, load, page } = await render({ ...mats, entries: [{ ...line, kind: 'ADDED' }] });
      const open = async () => { page.querySelector<HTMLButtonElement>('.page-head button')!.click(); await step(); };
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
});
