import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';

import { ptaRequestHeader } from '../api';
import { AuthService } from '../auth/auth.service';
import { ArticleFormPage } from './article-form-page';

describe('ArticleFormPage', () => {
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideRouter([]), provideHttpClient(withInterceptors([ptaRequestHeader])), provideHttpClientTesting(),
        // François' business: prices in euros
        { provide: AuthService, useValue: { currency: signal('EUR') } }],
    });
    http = TestBed.inject(HttpTestingController);
  });

  function set(page: HTMLElement, name: string, value: string) {
    const field = page.querySelector<HTMLInputElement | HTMLTextAreaElement>(`[formcontrolname=${name}]`)!;
    field.value = value;
    field.dispatchEvent(new Event('input'));
  }

  it('creates an article with its tags and, for a session, its course details', async () => {
    const fixture = TestBed.createComponent(ArticleFormPage);
    fixture.detectChanges();
    http.expectOne('/api/articles/tags').flush(['SESSION', 'COURSE', 'SUBSCRIPTION']);
    await fixture.whenStable();
    fixture.detectChanges();
    const page = fixture.nativeElement as HTMLElement;

    expect(page.querySelector('[formcontrolname=price]')?.parentElement?.textContent).toContain('Price (EUR)');
    set(page, 'name', 'Pilates');
    set(page, 'description', 'Core and posture');
    set(page, 'price', '25');
    const boxes = [...page.querySelectorAll<HTMLInputElement>('.tags')[0].querySelectorAll('input')];
    boxes[0].click(); // SESSION
    boxes[1].click(); // COURSE
    fixture.detectChanges();
    expect(page.textContent).toContain('Course details');
    set(page, 'level', 'All levels');
    page.querySelector<HTMLFormElement>('form')!.dispatchEvent(new Event('submit'));

    const create = http.expectOne('/api/articles');
    expect(create.request.method).toBe('POST');
    expect(create.request.body).toEqual(expect.objectContaining({
      name: 'Pilates', description: 'Core and posture', price: 25, profile: ['SESSION', 'COURSE'], grants: [],
      course: expect.objectContaining({ level: 'All levels', objectives: [] }),
    }));
    create.flush({ id: 'a9', name: 'Pilates', onSale: true });
  });

  it('refuses to save without a name', async () => {
    const fixture = TestBed.createComponent(ArticleFormPage);
    fixture.detectChanges();
    http.expectOne('/api/articles/tags').flush([]);
    await fixture.whenStable();
    const page = fixture.nativeElement as HTMLElement;
    page.querySelector<HTMLFormElement>('form')!.dispatchEvent(new Event('submit'));
    fixture.detectChanges();
    http.expectNone('/api/articles');
    expect(page.querySelector('.message[role=alert]')?.textContent).toContain('required');
  });

  it('sells one of the business\'s programme templates', async () => {
    const fixture = TestBed.createComponent(ArticleFormPage);
    fixture.detectChanges();
    http.expectOne('/api/articles/tags').flush(['PASS', 'PROGRAM']);
    await fixture.whenStable();
    fixture.detectChanges();
    const page = fixture.nativeElement as HTMLElement;
    set(page, 'name', 'Programme Dance fit');
    set(page, 'description', 'Four weeks at home');
    set(page, 'price', '39');
    page.querySelectorAll<HTMLInputElement>('.tags')[0].querySelectorAll('input')[1].click(); // PROGRAM
    http.expectOne('/api/articles/programs').flush([{ id: 't1', title: 'Dance fit, 4 weeks', weeks: 4 }]);
    await new Promise(r => setTimeout(r));
    TestBed.tick();
    fixture.detectChanges();
    expect(page.textContent).toContain('The programme sold');

    // a programme names its template
    page.querySelector<HTMLFormElement>('form')!.dispatchEvent(new Event('submit'));
    fixture.detectChanges();
    http.expectNone('/api/articles');
    expect(page.querySelector('.message[role=alert]')?.textContent).toContain('Choose the template');

    const select = page.querySelector<HTMLSelectElement>('[formcontrolname=program]')!;
    expect([...select.options].map(o => o.textContent?.trim())).toEqual(['Choose the template it sells.', 'Dance fit, 4 weeks · 4 weeks']);
    select.value = 't1';
    select.dispatchEvent(new Event('change'));
    page.querySelector<HTMLFormElement>('form')!.dispatchEvent(new Event('submit'));
    const create = http.expectOne('/api/articles');
    expect(create.request.body).toEqual(expect.objectContaining({ profile: ['PROGRAM'], program: 't1', course: null }));
    create.flush({ id: 'a10', name: 'Programme Dance fit', onSale: true });
  });
});
