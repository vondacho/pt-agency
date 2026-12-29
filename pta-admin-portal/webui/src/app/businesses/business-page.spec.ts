import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';

import { Business } from './businesses.service';
import { BusinessPage } from './business-page';

describe('BusinessPage', () => {
  let http: HttpTestingController;

  const lucia: Business = {
    id: 'lucia-nunez', name: 'Lucia Núñez', status: 'ACTIVE', currency: 'CHF', offerings: ['GROUP_CLASSES'],
    hosts: [{ host: 'lucia-nunez.localhost', portal: 'WWW' }], signIn: true,
    people: [{ id: 'u1', email: 'lucia@example.ch', firstName: 'Lucia', roles: ['owner', 'coach'], pending: false }],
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
    const put = http.expectOne('/api/businesses');
    expect(put.request.method).toBe('POST');
    expect(put.request.body).toEqual({ id: 'studio-nord', name: 'Studio Nord', status: 'ACTIVE', currency: 'CHF', offerings: ['GROUP_CLASSES'],
      hosts: [{ host: 'studio-nord.ch', portal: 'WWW' }], languages: ['fr', 'en'], defaultLanguage: 'fr' });
    put.flush({ ...lucia, id: 'studio-nord', name: 'Studio Nord', people: [] });
    await fixture.whenStable();
    expect(navigate).toHaveBeenCalledWith(['/businesses', 'studio-nord']);
  });

  async function open(business: Business, files: 'none' | 'unread' = 'none') {
    const fixture = TestBed.createComponent(BusinessPage);
    fixture.componentRef.setInput('id', 'lucia-nunez');
    fixture.detectChanges();
    http.expectOne('/api/businesses/lucia-nunez').flush(business);
    const get = http.expectOne('/api/businesses/lucia-nunez/files');
    if (files === 'none') get.flush([]);
    else get.flush({ code: 'RegistryUnavailable' }, { status: 502, statusText: 'Bad Gateway' });
    const settle = async () => {
      // the answers' handlers first
      await new Promise(done => setTimeout(done));
      await fixture.whenStable();
      fixture.detectChanges();
    };
    await settle();
    return { page: fixture.nativeElement as HTMLElement, settle };
  }
  const press = (page: HTMLElement, text: string) =>
    [...page.querySelectorAll('button')].filter(b => b.textContent?.trim() === text).at(-1)!.click();

  it('adds an owner, and keeps what is typed of the business', async () => {
    const { page, settle } = await open(lucia);
    input(page, 'Name', 'Lucia & Co');
    input(page, 'E-mail', 'nina@example.ch');
    input(page, 'First name (if new)', 'Nina');
    press(page, 'Add an owner');
    const add = http.expectOne('/api/businesses/lucia-nunez/owners');
    expect(add.request.body).toEqual({ email: 'nina@example.ch', firstName: 'Nina', lastName: '' });
    const nina = { id: 'u7', email: 'nina@example.ch', firstName: 'Nina', roles: ['owner' as const], pending: true };
    add.flush({ business: { ...lucia, people: [...lucia.people!, nina] }, told: false });
    await settle();
    expect(page.querySelector('[role="alert"]')?.textContent).toContain('the e-mail did not leave');
    expect(page.querySelector('[data-people]')?.textContent).toContain('Invited');
    expect(page.querySelector<HTMLInputElement>('input[name="name"]')!.value).toBe('Lucia & Co');

    press(page, 'Send the invitation again');
    http.expectOne('/api/businesses/lucia-nunez/owners/u7/invitation').flush(null);
    await settle();
    expect(page.querySelector('[role="status"]')?.textContent).toContain('sent to nina@example.ch again');
  });

  it('asks before an owner is removed, and never removes the last one', async () => {
    const ask = vi.spyOn(window, 'confirm').mockReturnValue(false);
    const { page, settle } = await open(lucia);
    press(page, 'Remove');
    await settle();
    expect(ask).not.toHaveBeenCalled();
    expect(page.querySelector('[role="alert"]')?.textContent).toContain('keeps one owner at least');
    ask.mockRestore();
  });

  it('asks before a business is suspended', async () => {
    const ask = vi.spyOn(window, 'confirm').mockReturnValue(false);
    const { page, settle } = await open(lucia);
    input(page, 'Status', 'SUSPENDED');
    page.querySelector<HTMLButtonElement>('[data-business] button[type="submit"]')!.click();
    await settle();
    expect(ask).toHaveBeenCalledOnce();
    http.expectNone('/api/businesses/lucia-nunez');
    ask.mockRestore();
  });

  it('says when the files, or who works there, cannot be read', async () => {
    const { page, settle } = await open({ ...lucia, signIn: undefined, people: undefined }, 'unread');
    expect(page.querySelector('.empty')).toBeNull();
    expect(page.querySelector('[data-people-unread]')).not.toBeNull();
    page.querySelector<HTMLButtonElement>('[data-files-unread] button')!.click();
    http.expectOne('/api/businesses/lucia-nunez/files').flush([]);
    await settle();
    expect(page.textContent).toContain('No brand file yet');
  });

  it('shows the brand files, uploads one under the name the portals look for, and removes one at the second click', async () => {
    const fixture = TestBed.createComponent(BusinessPage);
    fixture.componentRef.setInput('id', 'lucia-nunez');
    fixture.detectChanges();
    http.expectOne('/api/businesses/lucia-nunez').flush(lucia);
    http.expectOne('/api/businesses/lucia-nunez/files').flush([
      { name: 'logo.png', contentType: 'image/png', size: 13045, width: 512, height: 512 },
      { name: 'theme.css', contentType: 'text/css; charset=utf-8', size: 120 }]);
    await fixture.whenStable();
    fixture.detectChanges();
    const page = fixture.nativeElement as HTMLElement;
    expect(page.querySelector<HTMLImageElement>('img.brand-preview')!.getAttribute('src')).toBe('/api/businesses/lucia-nunez/files/logo.png?v=0');
    expect(page.querySelector('.brand-files')!.textContent).toContain('13 KB · 512 × 512');

    const picker = page.querySelector<HTMLInputElement>('input[data-add]')!;
    const banner = new File([new Uint8Array([0xff, 0xd8, 0xff])], 'Banner-1.JPEG', { type: 'image/jpeg' });
    Object.defineProperty(picker, 'files', { value: [banner] });
    picker.dispatchEvent(new Event('change'));
    fixture.detectChanges();
    [...page.querySelectorAll('button')].find(b => b.textContent === 'Upload')!.click();
    const put = http.expectOne('/api/businesses/lucia-nunez/files/banner-1.jpg');
    expect(put.request.method).toBe('PUT');
    expect(put.request.body).toBe(banner);
    put.flush({ name: 'banner-1.jpg', contentType: 'image/jpeg', size: 3 });
    await Promise.resolve();
    http.expectOne('/api/businesses/lucia-nunez/files').flush([{ name: 'theme.css', contentType: 'text/css', size: 120 }]);
    await fixture.whenStable();
    fixture.detectChanges();
    expect(page.querySelector('[role="status"]')?.textContent).toContain('banner-1.jpg is saved');

    const remove = page.querySelector<HTMLButtonElement>('[data-remove="theme.css"]')!;
    remove.click();
    fixture.detectChanges();
    expect(remove.textContent?.trim()).toBe('Really remove');
    http.expectNone(r => r.method === 'DELETE');
    remove.click();
    const del = http.expectOne('/api/businesses/lucia-nunez/files/theme.css');
    expect(del.request.method).toBe('DELETE');
    del.flush(null);
    await Promise.resolve();
    http.expectOne('/api/businesses/lucia-nunez/files').flush([]);
    await fixture.whenStable();
    fixture.detectChanges();
    expect(page.querySelector('.empty')?.textContent).toContain('No brand file yet');
  });

  async function brandPage(existing: { name: string; contentType: string; size: number }[]) {
    const fixture = TestBed.createComponent(BusinessPage);
    fixture.componentRef.setInput('id', 'lucia-nunez');
    fixture.detectChanges();
    http.expectOne('/api/businesses/lucia-nunez').flush(lucia);
    http.expectOne('/api/businesses/lucia-nunez/files').flush(existing);
    await fixture.whenStable();
    fixture.detectChanges();
    return fixture;
  }

  /** Answers the PUT of each brand file in turn, then the list. */
  async function save(names: string[]) {
    for (const name of names) {
      await vi.waitFor(() => http.expectOne(`/api/businesses/lucia-nunez/files/${name}`).flush({ name, contentType: 'x', size: 1 }));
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
    await vi.waitFor(() => http.expectOne('/api/businesses/lucia-nunez/files').flush([]));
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
    await vi.waitFor(() => http.expectOne('/api/businesses/lucia-nunez/files').flush([]));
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
