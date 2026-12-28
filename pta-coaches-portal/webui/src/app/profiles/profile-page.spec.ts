import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { ActivatedRoute, convertToParamMap, provideRouter } from '@angular/router';

import { Vocabulary } from '../library/library.service';
import { ClientProfile } from './profiles.service';
import { ProfilePage } from './profile-page';
import { ProfilesPage } from './profiles-page';

describe('Profiles', () => {
  let http: HttpTestingController;
  const CAMILLE = '21000000-0000-0000-0000-000000000001';

  const vocabulary: Vocabulary = {
    levels: ['BEGINNER', 'INTERMEDIATE', 'ADVANCED'], muscles: [], patterns: [], equipment: ['NONE', 'MAT', 'BANDS'],
    goals: ['CARDIO', 'STRENGTH'], contraindications: ['KNEE', 'PREGNANCY'], visibilities: ['PRIVATE'], languages: ['en'],
  };
  const camille: ClientProfile = {
    customer: CAMILLE, business: 'lucia-nunez', name: 'Camille Roux', email: 'camille@example.com',
    anamnesis: {
      customer: CAMILLE, version: 1, goals: ['CARDIO'], level: 'BEGINNER', sessionsPerWeek: 2, minutesPerSession: 60,
      equipment: ['MAT', 'NONE'], conditions: ['KNEE'], injuries: 'Meniscus, 2023', screening: { BONE_OR_JOINT: true, CHEST_PAIN: false },
      consent: { at: '2026-12-01T18:00:00Z', text: 'health-data-2026-12' }, submittedAt: '2026-12-01T18:00:00Z',
      review: null, doctorFirst: true, reviewed: false,
    },
    history: [{ version: 1, submittedAt: '2026-12-01T18:00:00Z', doctorFirst: true, reviewed: false }],
    fittings: [
      { exercise: { id: 'x1', name: { en: 'Reggaeton squat jump' } } as never, suitable: false, levelOk: true, equipmentOk: true, flags: ['KNEE'] },
      { exercise: { id: 'x2', name: { en: 'Hip circles' } } as never, suitable: true, levelOk: true, equipmentOk: true, flags: [] },
    ],
  };

  async function settle(fixture: { detectChanges(): void; whenStable(): Promise<unknown> }) {
    await new Promise(resolve => setTimeout(resolve));
    TestBed.tick();
    fixture.detectChanges();
  }

  function setUp(business: string | null) {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([]),
        { provide: ActivatedRoute, useValue: { snapshot: {
          paramMap: convertToParamMap({ customer: CAMILLE }),
          queryParamMap: convertToParamMap(business ? { business } : {}) } } }],
    });
    http = TestBed.inject(HttpTestingController);
  }

  it('lists the profiles to review', async () => {
    setUp(null);
    const fixture = TestBed.createComponent(ProfilesPage);
    fixture.detectChanges();
    http.expectOne('/api/profiles/to-review').flush([{ customer: CAMILLE, name: 'Camille Roux', submittedAt: '2026-12-01T18:00:00Z', doctorFirst: true }]);
    await settle(fixture);
    const page = fixture.nativeElement as HTMLElement;
    expect(page.querySelector('.to-review a')!.textContent).toBe('Camille Roux');
    expect(page.querySelector('.to-review .badge')!.textContent).toContain('Doctor first');
  });

  it("shows a client's answers, the doctor warning and the library flagged for them", async () => {
    setUp(null);
    const fixture = TestBed.createComponent(ProfilePage);
    fixture.detectChanges();
    http.expectOne('/api/library/vocabulary').flush(vocabulary);
    http.expectOne(`/api/profiles/${CAMILLE}`).flush(camille);
    await settle(fixture);
    const page = fixture.nativeElement as HTMLElement;
    expect(page.querySelector('h1')!.textContent).toBe('Camille Roux');
    expect(page.querySelector('[role=alert]')!.textContent).toContain('Bone, joint or muscle problem');
    expect(page.querySelector('.profile-answers')!.textContent).toContain('Meniscus, 2023');
    expect(page.querySelector('.fittings')!.textContent).toContain('1 suitable, 1 flagged');
    expect(page.querySelector('.flagged')!.textContent).toContain('Reggaeton squat jump');
  });

  const programmes = (query: string) => http.expectOne(r => r.url === '/api/programs' && r.params.has(query));
  const template = { id: 't1', title: 'First steps', weeks: 4, status: 'DRAFT', author: 'lea', updatedAt: '', sessions: [] };

  /** From the agenda, the client's business is named. */
  async function fromTheAgenda(of: string) {
    setUp(of);
    const fixture = TestBed.createComponent(ProfilePage);
    fixture.detectChanges();
    http.expectOne('/api/me').flush({ name: 'Léa', coach: true, business: { id: 'lucia-nunez', name: 'Lucia Núñez' } });
    http.expectOne('/api/library/vocabulary').flush(vocabulary);
    http.expectOne(r => r.url === `/api/profiles/${CAMILLE}`).flush({ ...camille, anamnesis: null, fittings: [] });
    await settle(fixture);
    return fixture;
  }

  it("shows the programmes of a client of the workspace's own business, not of another's", async () => {
    const fixture = await fromTheAgenda('lucia-nunez');
    programmes('customer').flush([{ ...template, id: 'p1', title: 'Dance without pain', status: 'ASSIGNED', customer: CAMILLE }]);
    programmes('templates').flush([]);
    await settle(fixture);
    expect((fixture.nativeElement as HTMLElement).querySelector('.client-programs')!.textContent).toContain('Dance without pain');
    TestBed.resetTestingModule();
    const other = await fromTheAgenda('fabien-gerard');
    http.expectNone(r => r.url === '/api/programs');
    expect((other.nativeElement as HTMLElement).querySelector('.client-programs')).toBeNull();
  });

  it('says when the programmes cannot be read, or a template not copied', async () => {
    const fixture = await fromTheAgenda('lucia-nunez');
    const page = fixture.nativeElement as HTMLElement;
    programmes('customer').flush(null, { status: 502, statusText: 'Bad Gateway' });
    programmes('templates');
    await settle(fixture);
    expect(page.querySelector('.client-programs [role=alert]')!.textContent).toContain('The programmes cannot be read for now.');
    expect(page.textContent).not.toContain('No programme for this client yet');
    page.querySelector<HTMLButtonElement>('.client-programs button')!.click();
    programmes('customer').flush([]);
    programmes('templates').flush([template]);
    await settle(fixture);
    expect(page.querySelector('.client-programs [role=alert]')).toBeNull();
    const choice = page.querySelector<HTMLSelectElement>('select[name=template]')!;
    choice.value = 't1';
    choice.dispatchEvent(new Event('change'));
    http.expectOne('/api/programs/t1/copy').flush({ detail: 'Programmes are temporarily unavailable.' }, { status: 502, statusText: 'Bad Gateway' });
    await settle(fixture);
    expect(page.querySelector('.client-programs [role=alert]')!.textContent).toBe('Programmes are temporarily unavailable.');
    expect(choice.value).toBe('');
  });

  it('reviews it, in the business named', async () => {
    setUp('fabien-gerard');
    const fixture = TestBed.createComponent(ProfilePage);
    fixture.detectChanges();
    http.expectOne('/api/library/vocabulary').flush(vocabulary);
    http.expectOne(r => r.url === `/api/profiles/${CAMILLE}` && r.params.get('business') === 'fabien-gerard').flush(camille);
    await settle(fixture);
    const page = fixture.nativeElement as HTMLElement;
    const pregnancy = [...page.querySelectorAll<HTMLLabelElement>('form label')].find(l => l.textContent!.includes('Pregnancy'))!.querySelector('input')!;
    pregnancy.click();
    const notes = page.querySelector('textarea[name=reviewNotes]') as HTMLTextAreaElement;
    notes.value = 'No jumps for now.';
    notes.dispatchEvent(new Event('input'));
    (page.querySelector('form') as HTMLFormElement).dispatchEvent(new Event('submit'));
    const post = http.expectOne(r => r.method === 'POST' && r.url === `/api/profiles/${CAMILLE}/review`);
    expect(post.request.params.get('business')).toBe('fabien-gerard');
    expect(post.request.body.conditions).toEqual(['KNEE', 'PREGNANCY']);
    expect(post.request.body.reviewNotes).toBe('No jumps for now.');
    expect(post.request.body.equipment).toEqual(['MAT']);
    expect(post.request.body.medications).toBe('');
    post.flush({});
    await settle(fixture);
    const reviewed = { ...camille, anamnesis: { ...camille.anamnesis!, reviewed: true, review: { coach: 'lea', at: '2026-12-05T09:00:00Z' } } };
    http.expectOne(r => r.url === `/api/profiles/${CAMILLE}`).flush(reviewed);
    await settle(fixture);
    expect(page.querySelector('[role=status]')!.textContent).toContain('Review saved');
    expect(page.querySelector('.page-head .badge')!.textContent).toContain('Reviewed on');
  });

  it('keeps what the coach wrote when the client changed their profile, and shows the new one', async () => {
    setUp(null);
    const fixture = TestBed.createComponent(ProfilePage);
    fixture.detectChanges();
    http.expectOne('/api/library/vocabulary').flush(vocabulary);
    http.expectOne(`/api/profiles/${CAMILLE}`).flush(camille);
    await settle(fixture);
    const page = fixture.nativeElement as HTMLElement;
    const notes = () => page.querySelector('textarea[name=reviewNotes]') as HTMLTextAreaElement;
    const save = () => page.querySelector('form button[type=submit]') as HTMLButtonElement;
    notes().value = 'No jumps for now.';
    notes().dispatchEvent(new Event('input'));
    (page.querySelector('form') as HTMLFormElement).dispatchEvent(new Event('submit'));
    const post = http.expectOne(`/api/profiles/${CAMILLE}/review`);
    expect(post.request.body.read).toEqual({ version: 1, submittedAt: '2026-12-01T18:00:00Z' });
    post.flush({ detail: 'This profile changed.' }, { status: 409, statusText: 'Conflict' });
    await settle(fixture);
    const alert = page.querySelector('form [role=alert]')!;
    expect(alert.textContent).toContain('your review was not saved');
    expect(notes().value).toBe('No jumps for now.');
    expect(save().disabled).toBe(true);
    alert.querySelector('button')!.click();
    const changed = { ...camille, anamnesis: { ...camille.anamnesis!, version: 2, injuries: 'Meniscus, and the other knee', submittedAt: '2026-12-02T18:00:00Z' } };
    http.expectOne(`/api/profiles/${CAMILLE}`).flush(changed);
    await settle(fixture);
    expect(page.querySelector('.profile-answers')!.textContent).toContain('the other knee');
    expect(notes().value).toBe('No jumps for now.');
    expect(page.querySelector('form [role=alert]')).toBeNull();
    (page.querySelector('form') as HTMLFormElement).dispatchEvent(new Event('submit'));
    const again = http.expectOne(`/api/profiles/${CAMILLE}/review`);
    expect(again.request.body.read.version).toBe(2);
    expect(again.request.body.injuries).toBe('Meniscus, and the other knee');
  });
});
