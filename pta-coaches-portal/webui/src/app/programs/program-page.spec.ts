import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { ActivatedRoute, convertToParamMap, provideRouter } from '@angular/router';

import { ptaRequestHeader } from '../api';
import { ProgramPage } from './program-page';

const CAMILLE = '21000000-0000-0000-0000-000000000001';
const exercise = (id: string, en: string, patterns: string[] = []) =>
  ({ id, name: { en }, description: {}, steps: [], pictures: [], patterns, muscles: [], equipment: [], goals: [], contraindications: [], level: 'BEGINNER', visibility: 'PRIVATE' });
const salsa = exercise('e1', 'Salsa basic step', ['DANCE']);
const jump = exercise('e2', 'Reggaeton squat jump');

describe('ProgramPage', () => {
  let http: HttpTestingController;

  async function settle(fixture: { detectChanges(): void }) {
    await new Promise(r => setTimeout(r));
    TestBed.tick();
    fixture.detectChanges();
  }

  function render(id: string | null, customer: string | null) {
    TestBed.configureTestingModule({
      providers: [provideRouter([{ path: 'programs/:id', component: ProgramPage }]), provideHttpClient(withInterceptors([ptaRequestHeader])), provideHttpClientTesting(),
        { provide: ActivatedRoute, useValue: { snapshot: { paramMap: convertToParamMap(id ? { id } : {}), queryParamMap: convertToParamMap(customer ? { customer } : {}) } } }],
    });
    http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(ProgramPage);
    fixture.detectChanges();
    return fixture;
  }

  afterEach(() => http.verify());

  it('builds a programme for a client from the library matched to their profile, and assigns it', async () => {
    const fixture = render('new', CAMILLE);
    http.expectOne(`/api/profiles/${CAMILLE}`).flush({ customer: CAMILLE, business: 'lucia-nunez', name: 'Camille Roux', history: [],
      fittings: [{ exercise: salsa, suitable: true, levelOk: true, equipmentOk: true, flags: [] },
        { exercise: jump, suitable: false, levelOk: true, equipmentOk: true, flags: ['KNEE'] }] });
    await settle(fixture);
    const page = fixture.nativeElement as HTMLElement;
    expect(page.textContent).toContain('For Camille Roux');

    const title = page.querySelector<HTMLInputElement>('input[name="title"]')!;
    title.value = 'Dance without pain';
    title.dispatchEvent(new Event('input'));
    [...page.querySelectorAll<HTMLButtonElement>('button')].find(b => b.textContent?.includes('Add an exercise'))!.click();
    fixture.detectChanges();
    const choices = [...page.querySelectorAll<HTMLButtonElement>('.choice')];
    expect(choices.map(c => c.textContent?.trim())).toEqual(['Salsa basic step', 'Reggaeton squat jump Knee']);
    choices[0].click();
    fixture.detectChanges();
    // a dance step is done for a time
    expect(page.querySelector('.block strong')?.textContent).toBe('Salsa basic step');
    expect(page.querySelector<HTMLInputElement>('.block input[aria-label="Seconds"]')?.value).toBe('30');

    [...page.querySelectorAll<HTMLButtonElement>('button')].find(b => b.textContent?.includes('Assign to the client'))!.click();
    const create = http.expectOne('/api/programs');
    expect(create.request.method).toBe('POST');
    expect(create.request.body).toMatchObject({ customer: CAMILLE, title: 'Dance without pain', status: 'ASSIGNED',
      sessions: [{ name: 'A', blocks: [{ exercise: 'e1', sets: 3, seconds: 30, restSeconds: 60 }] }] });
    create.flush({ ...create.request.body, id: 'p1', author: 'lea', updatedAt: '2026-12-05T10:00:00Z' });
    await settle(fixture);
    await settle(fixture);
    expect(page.querySelector('[role="status"]')?.textContent).toContain('the client sees it');
  });

  it("warns that exercises are not checked against a client's profile, and asks again keeping what was written", async () => {
    const fixture = render('new', CAMILLE);
    const page = fixture.nativeElement as HTMLElement;
    http.expectOne(`/api/profiles/${CAMILLE}`).flush(null, { status: 502, statusText: 'Bad Gateway' });
    await settle(fixture);
    http.expectOne(r => r.url === '/api/library/exercises').flush([salsa, jump]);
    await settle(fixture);
    expect(page.querySelector('[data-unchecked]')?.textContent).toContain('cannot be read for now: the exercises are not checked against their health');
    const title = page.querySelector<HTMLInputElement>('input[name="title"]')!;
    title.value = 'Dance without pain';
    title.dispatchEvent(new Event('input'));
    page.querySelector<HTMLButtonElement>('[data-unchecked] button')!.click();
    // none: said too
    http.expectOne(`/api/profiles/${CAMILLE}`).flush({ customer: CAMILLE, business: 'lucia-nunez', name: 'Camille Roux', history: [], fittings: [] });
    await settle(fixture);
    expect(page.querySelector('[data-unchecked]')?.textContent).toContain('This client has no training profile');
    expect(page.querySelector('[data-unchecked] button')).toBeNull();
    expect(page.querySelector<HTMLInputElement>('input[name="title"]')!.value).toBe('Dance without pain');
  });

  it('opens a template, refusing to save it without a title', async () => {
    const fixture = render('t1', null);
    http.expectOne('/api/programs/t1').flush({ program: { id: 't1', title: '', weeks: 4, status: 'DRAFT', author: 'lea', updatedAt: '',
      sessions: [{ name: 'Warm up', blocks: [{ exercise: 'e1', sets: 2, seconds: 60 }] }] }, exercises: { e1: salsa } });
    await settle(fixture);
    http.expectOne(r => r.url === '/api/library/exercises').flush([salsa]);
    await settle(fixture);
    const page = fixture.nativeElement as HTMLElement;
    expect(page.querySelector('.badge')?.textContent).toBe('Template');
    expect(page.textContent).not.toContain('Assign to the client');
    expect(page.querySelector('.block strong')?.textContent).toBe('Salsa basic step');
    page.querySelector<HTMLFormElement>('form')!.dispatchEvent(new Event('submit'));
    fixture.detectChanges();
    expect(page.querySelector('[role="alert"]')?.textContent).toContain('Give the programme a title.');
  });
});
