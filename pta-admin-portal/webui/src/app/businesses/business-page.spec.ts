import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';

import { Business } from './businesses.service';
import { BusinessPage } from './business-page';

describe('BusinessPage', () => {
  let http: HttpTestingController;

  const luisa: Business = {
    id: 'luisa-castaneda', name: 'Luisa Castañeda', status: 'ACTIVE', currency: 'CHF', offerings: ['GROUP_CLASSES'],
    hosts: [{ host: 'luisa-castaneda.localhost', portal: 'WWW' }], signIn: true,
    people: [{ id: 'u1', email: 'luisa@example.ch', firstName: 'Luisa', roles: ['owner', 'coach'], pending: false }],
  };

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()] });
    http = TestBed.inject(HttpTestingController);
  });

  function input(page: HTMLElement, label: string, value: string) {
    const field = [...page.querySelectorAll('label.field')].find(l => l.querySelector('span')?.textContent === label)!;
    const el = field.querySelector('input, select') as HTMLInputElement;
    el.value = value;
    el.dispatchEvent(new Event(el.tagName === 'SELECT' ? 'change' : 'input'));
  }

  function check(page: HTMLElement, text: string) {
    const box = [...page.querySelectorAll('label.inline')].find(l => l.textContent?.trim() === text)!.querySelector('input')!;
    box.checked = true;
    box.dispatchEvent(new Event('change'));
  }

  it('registers a new business with its hosts, then shows it', async () => {
    const navigate = vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
    const fixture = TestBed.createComponent(BusinessPage);
    fixture.detectChanges();
    const page = fixture.nativeElement as HTMLElement;
    input(page, 'Slug (its id, for good)', 'studio-nord');
    input(page, 'Name', 'Studio Nord');
    check(page, 'Group classes');
    // its languages: French and English, French first
    for (const off of ['de', 'es', 'pt']) {
      const box = page.querySelector<HTMLInputElement>(`[data-language="${off}"]`)!;
      box.checked = false;
      box.dispatchEvent(new Event('change'));
    }
    fixture.detectChanges();
    input(page, 'Default language', 'fr');
    [...page.querySelectorAll('button')].find(b => b.textContent === 'Add a host')!.click();
    fixture.detectChanges();
    input(page, 'Host', 'studio-nord.ch');
    fixture.detectChanges();
    (page.querySelector('button[type="submit"]') as HTMLButtonElement).click();
    const put = http.expectOne('/api/businesses/studio-nord');
    expect(put.request.method).toBe('PUT');
    expect(put.request.body).toEqual({ name: 'Studio Nord', status: 'ACTIVE', currency: 'CHF', offerings: ['GROUP_CLASSES'],
      hosts: [{ host: 'studio-nord.ch', portal: 'WWW' }], languages: ['fr', 'en'], defaultLanguage: 'fr' });
    put.flush({ ...luisa, id: 'studio-nord', name: 'Studio Nord', people: [] });
    await fixture.whenStable();
    expect(navigate).toHaveBeenCalledWith(['/businesses', 'studio-nord']);
  });

  it('gives someone roles in the business, and takes them back', async () => {
    const fixture = TestBed.createComponent(BusinessPage);
    fixture.componentRef.setInput('id', 'luisa-castaneda');
    fixture.detectChanges();
    http.expectOne('/api/businesses/luisa-castaneda').flush(luisa);
    await fixture.whenStable();
    fixture.detectChanges();
    const page = fixture.nativeElement as HTMLElement;
    const boxes = [...page.querySelectorAll<HTMLInputElement>('tbody input[type="checkbox"]')];
    expect(boxes.map(b => b.checked)).toEqual([true, false, true]);

    input(page, 'E-mail', 'nina@example.ch');
    input(page, 'First name (if new)', 'Nina');
    check(page, 'staff');
    fixture.detectChanges();
    [...page.querySelectorAll('button')].find(b => b.textContent === 'Add')!.click();
    const add = http.expectOne('/api/businesses/luisa-castaneda/people');
    expect(add.request.body).toEqual({ email: 'nina@example.ch', firstName: 'Nina', lastName: '', roles: ['staff'] });
    add.flush(luisa);
    await fixture.whenStable();
    fixture.detectChanges();

    boxes[2].checked = false;
    boxes[2].dispatchEvent(new Event('change'));
    const take = http.expectOne('/api/businesses/luisa-castaneda/people');
    expect(take.request.body).toEqual({ email: 'luisa@example.ch', roles: ['owner'] });
    take.flush(luisa);
    await fixture.whenStable();
    fixture.detectChanges();
    expect(page.querySelector('[role="status"]')?.textContent).toContain('luisa@example.ch: owner');
  });
});
