import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';

import { ptaRequestHeader } from '../api';
import { AuthService } from '../auth/auth.service';
import { configure } from '../i18n/i18n';
import { ArticleFormPage } from './article-form-page';

describe('ArticleFormPage', () => {
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideRouter([]), provideHttpClient(withInterceptors([ptaRequestHeader])), provideHttpClientTesting(),
        // François' business: prices in euros
        { provide: AuthService, useValue: { currency: signal('EUR'), owner: signal(true) } }],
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
    http.expectOne('/api/articles').flush([
      { id: 'p1', name: 'Card', profile: ['PASS'], grants: ['SESSION', 'COURSE'], onSale: true },
      { id: 'p2', name: 'Zumba card', profile: ['PASS'], grants: ['SESSION', 'COURSE', 'ZUMBA'], onSale: true },
      { id: 'p3', name: 'Coaching card', profile: ['PASS'], grants: ['SESSION', 'PERSONAL_TRAINING'], onSale: true }]);
    await fixture.whenStable();
    fixture.detectChanges();
    const page = fixture.nativeElement as HTMLElement;

    expect(page.querySelector('[formcontrolname=price]')?.parentElement?.textContent).toContain('Price (EUR)');
    set(page, 'name', 'Pilates');
    set(page, 'description', 'Core and posture');
    set(page, 'price', '25');
    page.querySelector<HTMLFormElement>('form')!.dispatchEvent(new Event('submit'));
    fixture.detectChanges();
    http.expectNone('/api/articles');
    expect(page.querySelector('.message[role=alert]')?.textContent).toContain('Choose what the article is');

    page.querySelector<HTMLInputElement>('input[value=GROUP]')!.click();
    fixture.detectChanges();
    expect(page.querySelector('.matches')?.textContent).toMatch(/Opened by:.*Card.*Zumba card/);
    expect(page.querySelector('.matches')?.textContent).not.toContain('Coaching');
    // a theme narrows what opens it
    page.querySelector<HTMLInputElement>('[data-group=themes] input[value=ZUMBA]')!.click();
    fixture.detectChanges();
    expect([...page.querySelectorAll('.matches .badge')].map(b => b.textContent?.trim())).toEqual(['Zumba card']);
    const theme = page.querySelector<HTMLInputElement>('input[name=theme]')!;
    theme.value = 'Ski kids';
    theme.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter' }));
    fixture.detectChanges();
    expect(page.querySelector('.matches')?.textContent).toContain('No subscription or pass opens it');
    set(page, 'level', 'All levels');
    set(page, 'objectives', 'Core\n\nPosture');
    page.querySelector<HTMLFormElement>('form')!.dispatchEvent(new Event('submit'));

    const create = http.expectOne('/api/articles');
    expect(create.request.method).toBe('POST');
    expect(create.request.body).toEqual(expect.objectContaining({
      name: 'Pilates', description: 'Core and posture', price: 25, profile: ['SESSION', 'COURSE', 'ZUMBA', 'SKI_KIDS'], grants: [],
      course: expect.objectContaining({ level: 'All levels', objectives: ['Core', 'Posture'] }),
    }));
    create.flush({ id: 'a9', name: 'Pilates', onSale: true });
  });

  it.each([
    ['on sale', '2020-01-01', true, false],
    ['on sale later', '2999-01-01', false, false],
    ['whose sale has ended', '2020-01-01', false, true],
  ])('closes an article %s, when there is something to close', async (_, validFrom, onSale, disabled) => {
    const fixture = TestBed.createComponent(ArticleFormPage);
    fixture.componentRef.setInput('id', 'a1');
    fixture.detectChanges();
    for (const asked of http.match(() => true)) {
      asked.flush(asked.request.url === '/api/articles/a1'
        ? { id: 'a1', name: 'Card', description: '-', validFrom, price: 10, profile: ['PASS'], grants: ['SESSION'], onSale } : []);
    }
    await fixture.whenStable();
    fixture.detectChanges();
    const close = [...(fixture.nativeElement as HTMLElement).querySelectorAll('button')].find(b => b.textContent?.includes('Close (stop selling)'))!;
    expect(close.disabled).toBe(disabled);
  });

  it('refuses to save without a name', async () => {
    const fixture = TestBed.createComponent(ArticleFormPage);
    fixture.detectChanges();
    http.expectOne('/api/articles').flush([]);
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
    http.expectOne('/api/articles').flush([]);
    await fixture.whenStable();
    fixture.detectChanges();
    const page = fixture.nativeElement as HTMLElement;
    set(page, 'name', 'Programme Dance fit');
    set(page, 'description', 'Four weeks at home');
    set(page, 'price', '39');
    page.querySelector<HTMLInputElement>('input[value=PROGRAM]')!.click();
    fixture.detectChanges();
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

  it('translates its words in the other languages, the rest kept', async () => {
    configure(['fr', 'en'], 'fr');
    const fixture = TestBed.createComponent(ArticleFormPage);
    fixture.componentRef.setInput('id', 's1');
    fixture.detectChanges();
    http.expectOne('/api/articles').flush([]);
    http.expectOne('/api/articles/s1').flush({ id: 's1', name: 'Yoga doux', description: 'Pour tous', validFrom: '2026-01-01', price: 20,
      profile: ['SESSION', 'COURSE'], grants: [], onSale: true, translations: { en: { name: 'Soft yoga' }, de: { name: 'Sanftes Yoga' } } });
    await new Promise(r => setTimeout(r));
    fixture.detectChanges();
    const page = fixture.nativeElement as HTMLElement;
    const langs = [...page.querySelectorAll<HTMLButtonElement>('.brand-langs button')];
    expect(langs.map(l => l.textContent?.trim())).toEqual(['Français', 'English']);
    expect(page.querySelector<HTMLInputElement>('[formcontrolname=name]')!.value).toBe('Yoga doux');
    langs[1].click();
    fixture.detectChanges();
    expect(page.querySelector('[formcontrolname=name]')).toBeNull();
    const field = (name: string) => page.querySelector<HTMLInputElement>(`[name=${name}-en]`)!;
    expect(field('name').value).toBe('Soft yoga');
    for (const [name, value] of [['name', 'Gentle yoga'], ['description', 'For all'], ['objectives', 'Breathe\nStretch'], ['level', 'All levels'], ['prerequisites', 'None'], ['whatToBring', 'A mat']]) {
      field(name).value = value;
      field(name).dispatchEvent(new Event('input'));
    }
    page.querySelector<HTMLFormElement>('form')!.dispatchEvent(new Event('submit'));
    expect(http.expectOne('/api/articles/s1').request.body).toEqual(expect.objectContaining({ name: 'Yoga doux',
      translations: { en: { name: 'Gentle yoga', description: 'For all', objectives: ['Breathe', 'Stretch'], level: 'All levels', prerequisites: 'None', whatToBring: 'A mat' }, de: { name: 'Sanftes Yoga' } } }));
    configure(null, 'en');
  });

  it('changes a pass: what it opens, a trial, the rest kept', async () => {
    const fixture = TestBed.createComponent(ArticleFormPage);
    fixture.componentRef.setInput('id', 'p1');
    fixture.detectChanges();
    http.expectOne('/api/articles').flush([
      { id: 's1', name: 'Yoga', profile: ['SESSION', 'COURSE'], grants: [], onSale: true },
      { id: 's2', name: 'Coaching', profile: ['SESSION', 'PERSONAL_TRAINING'], grants: [], onSale: true }]);
    http.expectOne('/api/articles/p1').flush({ id: 'p1', name: 'Card', description: 'Ten classes', validFrom: '2026-01-01', price: 180,
      profile: ['ONE_YEAR', 'PASS'], grants: ['SESSION', 'COURSE'], quotaMax: 10, onSale: true });
    await new Promise(r => setTimeout(r));
    fixture.detectChanges();
    const page = fixture.nativeElement as HTMLElement;
    const opened = () => [...page.querySelectorAll('.matches .badge')].map(b => b.textContent?.trim());
    expect(page.querySelector<HTMLInputElement>('input[value=PASS]')!.checked).toBe(true);
    expect(page.querySelector<HTMLSelectElement>('select[name=duration]')!.value).toBe('ONE_YEAR');
    expect(opened()).toEqual(['Yoga']);

    page.querySelector<HTMLInputElement>('[data-group=grants] input[value=PERSONAL_TRAINING]')!.click();
    page.querySelector<HTMLInputElement>('input[name=trial]')!.click();
    expect(page.querySelector('[data-group=themes]')).toBeNull();
    fixture.detectChanges();
    expect(opened()).toEqual(['Yoga', 'Coaching']);

    page.querySelector<HTMLFormElement>('form')!.dispatchEvent(new Event('submit'));
    const change = http.expectOne('/api/articles/p1');
    expect(change.request.method).toBe('PUT');
    expect(change.request.body).toEqual(expect.objectContaining({
      profile: ['PASS', 'ONE_YEAR', 'TRIAL'], grants: ['SESSION', 'COURSE', 'PERSONAL_TRAINING'], quotaMax: 10 }));
  });

  it('marks a product sold out', async () => {
    const fixture = TestBed.createComponent(ArticleFormPage);
    fixture.componentRef.setInput('id', 'a9');
    fixture.detectChanges();
    http.expectOne('/api/articles').flush([]);
    http.expectOne('/api/articles/a9').flush({ id: 'a9', name: 'Bottle', description: '750 ml', validFrom: '2026-01-01', price: 24,
      profile: ['PRODUCT'], grants: [], onSale: true, soldOut: false });
    await fixture.whenStable();
    fixture.detectChanges();
    const page = fixture.nativeElement as HTMLElement;
    expect(page.querySelector('[formcontrolname=quotaMax]')).toBeNull();
    const soldOut = page.querySelector<HTMLInputElement>('input[name=soldOut]')!;
    expect(soldOut.checked).toBe(false);
    soldOut.click();
    fixture.detectChanges();
    page.querySelector<HTMLFormElement>('form')!.dispatchEvent(new Event('submit'));
    const saved = http.expectOne('/api/articles/a9');
    expect(saved.request.method).toBe('PUT');
    expect(saved.request.body).toMatchObject({ profile: ['PRODUCT'], soldOut: true, quotaMax: null });
    saved.flush({ ...saved.request.body, onSale: true });
    await fixture.whenStable();
  });

  it("sells one of the business's packs of exercises", async () => {
    const fixture = TestBed.createComponent(ArticleFormPage);
    fixture.detectChanges();
    http.expectOne('/api/articles').flush([]);
    const page = fixture.nativeElement as HTMLElement;
    set(page, 'name', 'Latin cardio');
    set(page, 'description', 'At home');
    page.querySelector<HTMLInputElement>('input[value=EXERCISES]')!.click();
    fixture.detectChanges();
    http.expectOne('/api/articles/packs').flush([{ id: 'k1', title: { fr: 'Cardio latino' }, exercises: 2 }, { id: 'k2', title: { en: 'Empty' }, exercises: 0 }]);
    await fixture.whenStable();
    fixture.detectChanges();
    const select = page.querySelector<HTMLSelectElement>('[formcontrolname=pack]')!;
    expect([...select.options].map(o => [o.textContent?.trim(), o.disabled])).toEqual([
      ['Choose the pack it sells', false], ['Cardio latino · 2 exercises', false], ['Empty · 0 exercises', true]]);
    expect(page.querySelector('[formcontrolname=quotaMax]')).toBeNull();
    page.querySelector<HTMLFormElement>('form')!.dispatchEvent(new Event('submit'));
    fixture.detectChanges();
    http.expectNone('/api/articles');
    select.value = 'k1';
    select.dispatchEvent(new Event('change'));
    page.querySelector<HTMLFormElement>('form')!.dispatchEvent(new Event('submit'));
    expect(http.expectOne('/api/articles').request.body).toMatchObject({ profile: ['EXERCISES'], pack: 'k1', quotaMax: null });
  });

  it('holds the files and videos of a digital product, once saved', async () => {
    const fixture = TestBed.createComponent(ArticleFormPage);
    fixture.detectChanges();
    http.expectOne('/api/articles').flush([]);
    const page = fixture.nativeElement as HTMLElement;
    page.querySelector<HTMLInputElement>('input[value=DIGITAL]')!.click();
    fixture.detectChanges();
    expect(page.querySelector('[data-save-first]')).not.toBeNull();
    expect(page.querySelector('input[type=file]')).toBeNull();

    fixture.componentRef.setInput('id', 'd1');
    fixture.detectChanges();
    http.expectOne('/api/articles/d1').flush({ id: 'd1', name: 'Warm-up', description: '-', validFrom: '2026-01-01', price: 12, profile: ['DIGITAL'],
      grants: [], onSale: true, contents: [{ id: 'c1', title: 'The video', url: 'https://vimeo.com/1' }] });
    await fixture.whenStable();
    fixture.detectChanges();
    const listed = () => [...page.querySelectorAll('[data-content] a')].map(a => [a.textContent, a.getAttribute('href')]);
    expect(listed()).toEqual([['The video', 'https://vimeo.com/1']]);

    // dropped: a file too large is refused before it is sent
    const drop = async (...files: File[]) => {
      const event = new Event('drop', { bubbles: true, cancelable: true });
      Object.assign(event, { dataTransfer: { files } });
      page.querySelector('.drop-zone')!.dispatchEvent(event);
      await fixture.whenStable();
      fixture.detectChanges();
    };
    const big = new File(['x'], 'long.mp4');
    Object.defineProperty(big, 'size', { value: 26 * 1024 * 1024 });
    await drop(big);
    http.expectNone(r => r.method === 'POST');
    expect(page.querySelector('pta-article-contents [role=alert]')?.textContent).toContain('long.mp4 is over 25 MB');

    void drop(new File(['%PDF-'], 'Plan.pdf'));
    const sent = http.expectOne('/api/articles/d1/contents/files?name=Plan.pdf');
    expect(sent.request.headers.get('X-PTA-Request')).toBe('1');
    sent.flush({ id: 'c2', title: 'Plan', fileName: 'Plan.pdf', contentType: 'application/pdf', size: 2_621_440 });
    await fixture.whenStable();
    fixture.detectChanges();
    expect(listed()[1]).toEqual(['Plan', '/api/articles/d1/contents/c2']);
    expect(page.querySelector('[data-content=c2]')?.textContent).toContain('Plan.pdf · 2.5 MB');

    // removing asks first
    const remove = page.querySelector<HTMLButtonElement>('[data-content=c1] button')!;
    remove.click();
    fixture.detectChanges();
    expect(page.querySelector('pta-article-contents')?.textContent).toContain('will no longer have it either');
    remove.click();
    http.expectOne('/api/articles/d1/contents/c1').flush(null);
    await fixture.whenStable();
    fixture.detectChanges();
    expect(listed().map(([title]) => title)).toEqual(['Plan']);
  });
});
