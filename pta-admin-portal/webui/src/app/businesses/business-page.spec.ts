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
    http.expectOne('/api/businesses/luisa-castaneda/files').flush([]);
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

  it('shows the brand files, uploads one under the name the portals look for, and removes one at the second click', async () => {
    const fixture = TestBed.createComponent(BusinessPage);
    fixture.componentRef.setInput('id', 'luisa-castaneda');
    fixture.detectChanges();
    http.expectOne('/api/businesses/luisa-castaneda').flush(luisa);
    http.expectOne('/api/businesses/luisa-castaneda/files').flush([
      { name: 'logo.png', contentType: 'image/png', size: 13045, width: 512, height: 512 },
      { name: 'theme.css', contentType: 'text/css; charset=utf-8', size: 120 }]);
    await fixture.whenStable();
    fixture.detectChanges();
    const page = fixture.nativeElement as HTMLElement;
    expect(page.querySelector<HTMLImageElement>('img.brand-preview')!.getAttribute('src')).toBe('/api/businesses/luisa-castaneda/files/logo.png?v=0');
    expect(page.querySelector('.brand-files')!.textContent).toContain('13 KB · 512 × 512');

    const picker = page.querySelector<HTMLInputElement>('input[data-add]')!;
    const banner = new File([new Uint8Array([0xff, 0xd8, 0xff])], 'Banner-1.JPEG', { type: 'image/jpeg' });
    Object.defineProperty(picker, 'files', { value: [banner] });
    picker.dispatchEvent(new Event('change'));
    fixture.detectChanges();
    [...page.querySelectorAll('button')].find(b => b.textContent === 'Upload')!.click();
    const put = http.expectOne('/api/businesses/luisa-castaneda/files/banner-1.jpg');
    expect(put.request.method).toBe('PUT');
    expect(put.request.body).toBe(banner);
    put.flush({ name: 'banner-1.jpg', contentType: 'image/jpeg', size: 3 });
    await Promise.resolve();
    http.expectOne('/api/businesses/luisa-castaneda/files').flush([{ name: 'theme.css', contentType: 'text/css', size: 120 }]);
    await fixture.whenStable();
    fixture.detectChanges();
    expect(page.querySelector('[role="status"]')?.textContent).toContain('banner-1.jpg is saved');

    const remove = page.querySelector<HTMLButtonElement>('[data-remove="theme.css"]')!;
    remove.click();
    fixture.detectChanges();
    expect(remove.textContent?.trim()).toBe('Really remove');
    http.expectNone(r => r.method === 'DELETE');
    remove.click();
    const del = http.expectOne('/api/businesses/luisa-castaneda/files/theme.css');
    expect(del.request.method).toBe('DELETE');
    del.flush(null);
    await Promise.resolve();
    http.expectOne('/api/businesses/luisa-castaneda/files').flush([]);
    await fixture.whenStable();
    fixture.detectChanges();
    expect(page.querySelector('.empty')?.textContent).toContain('No brand file yet');
  });

  async function brandPage(existing: { name: string; contentType: string; size: number }[]) {
    const fixture = TestBed.createComponent(BusinessPage);
    fixture.componentRef.setInput('id', 'luisa-castaneda');
    fixture.detectChanges();
    http.expectOne('/api/businesses/luisa-castaneda').flush(luisa);
    http.expectOne('/api/businesses/luisa-castaneda/files').flush(existing);
    await fixture.whenStable();
    fixture.detectChanges();
    return fixture;
  }

  /** Answers the PUT of each brand file in turn, then the list. */
  async function save(names: string[]) {
    for (const name of names) {
      await vi.waitFor(() => http.expectOne(`/api/businesses/luisa-castaneda/files/${name}`).flush({ name, contentType: 'x', size: 1 }));
    }
  }

  it('saves several files chosen together, each under the brand file its name says, and leaves out the others', async () => {
    const fixture = await brandPage([{ name: 'theme.css', contentType: 'text/css', size: 120 }]);
    const page = fixture.nativeElement as HTMLElement;
    const file = (name: string) => new File(['x'], name);
    const chosen = [file('Logo.PNG'), file('theme.css'), file('photo.jpg'), file('.DS_Store'), file('banner-2.jpeg'), file('Banner-2.JPG')];
    const picker = page.querySelector<HTMLInputElement>('input[data-add-all]')!;
    expect(picker.multiple).toBe(true);
    Object.defineProperty(picker, 'files', { value: chosen, configurable: true });
    picker.dispatchEvent(new Event('change'));

    await save(['logo.png', 'theme.css', 'banner-2.jpg']);
    const puts = http.match(r => r.method === 'PUT');
    expect(puts).toEqual([]);
    await vi.waitFor(() => http.expectOne('/api/businesses/luisa-castaneda/files').flush([]));
    await fixture.whenStable();
    fixture.detectChanges();

    expect(page.querySelector('[role="status"]')?.textContent).toContain('3 files saved');
    const lines = [...page.querySelectorAll('.dropped li')].map(li => [...li.querySelectorAll('span')].map(s => s.textContent!.trim()).join(' '));
    expect(lines).toEqual([
      'Logo.PNG → logo.png added',
      'theme.css replaced',
      'photo.jpg left out: not the name of a brand file',
      'banner-2.jpeg → banner-2.jpg left out: a later file has the same name',
      'Banner-2.JPG → banner-2.jpg added',
    ]);
  });

  it('takes files dropped on the area, and says so when none is a brand file', async () => {
    const fixture = await brandPage([]);
    const page = fixture.nativeElement as HTMLElement;
    const zone = page.querySelector<HTMLElement>('[data-drop]')!;
    const drop = (files: File[]) => {
      const event = new Event('drop', { cancelable: true });
      Object.defineProperty(event, 'dataTransfer', { value: { items: [], files } });
      zone.dispatchEvent(event);
      return event;
    };

    const over = new Event('dragover', { cancelable: true });
    zone.dispatchEvent(over);
    fixture.detectChanges();
    expect(over.defaultPrevented).toBe(true);
    expect(zone.classList).toContain('is-dragging');

    expect(drop([new File(['x'], 'favicon.ico')]).defaultPrevented).toBe(true);
    await save(['favicon.ico']);
    await vi.waitFor(() => http.expectOne('/api/businesses/luisa-castaneda/files').flush([]));
    await fixture.whenStable();
    fixture.detectChanges();
    expect(zone.classList).not.toContain('is-dragging');
    expect(page.querySelector('[role="status"]')?.textContent).toContain('1 file saved');

    drop([new File(['x'], 'notes.txt')]);
    await fixture.whenStable();
    fixture.detectChanges();
    http.expectNone(r => r.method === 'PUT');
    expect(page.querySelector('[role="alert"]')?.textContent).toContain('none has the name of a brand file');
  });
});
