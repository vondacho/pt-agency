import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';

import { AuthService } from '../auth/auth.service';
import { TrainingProfile, TrainingVocabulary } from './training-profile.service';
import { TrainingProfilePage } from './training-profile-page';

describe('TrainingProfilePage', () => {
  let http: HttpTestingController;

  const vocabulary: TrainingVocabulary = {
    levels: ['BEGINNER', 'INTERMEDIATE', 'ADVANCED'], goals: ['CARDIO', 'STRENGTH'], equipment: ['NONE', 'MAT'],
    contraindications: ['KNEE', 'PREGNANCY'], questions: ['CHEST_PAIN', 'DIZZINESS'],
  };
  const kept: TrainingProfile = {
    version: 2, goals: ['CARDIO'], level: 'BEGINNER', sessionsPerWeek: 2, minutesPerSession: 60, equipment: ['MAT', 'NONE'],
    conditions: ['KNEE'], injuries: 'Meniscus', screening: { CHEST_PAIN: false, DIZZINESS: false }, medications: null, notes: null,
    consent: { at: '2026-12-01T18:00:00Z', text: 'health-data-2026-12' }, submittedAt: '2026-12-01T18:00:00Z',
    review: { at: '2026-12-03T09:00:00Z' }, reviewed: true, doctorFirst: false,
  };

  /** Lets pending promises and effects run (whenStable would wait for open HTTP requests). */
  async function settle(fixture: { detectChanges(): void }) {
    await new Promise(resolve => setTimeout(resolve));
    TestBed.tick();
    fixture.detectChanges();
  }

  async function render(profile: TrainingProfile | null) {
    const fixture = TestBed.createComponent(TrainingProfilePage);
    fixture.detectChanges();
    http.expectOne('/api/me/training-profile/vocabulary').flush(vocabulary);
    const get = http.expectOne('/api/me/training-profile');
    if (profile) get.flush(profile); else get.flush(null, { status: 204, statusText: 'No Content' });
    await settle(fixture);
    return fixture;
  }

  function click(page: HTMLElement, selector: string, text?: string) {
    const all = [...page.querySelectorAll<HTMLElement>(selector)];
    const element = (text ? all.find(e => e.textContent!.includes(text)) : all[0])!;
    (element.querySelector('input') ?? element).click();
  }

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([]),
        { provide: AuthService, useValue: { me: () => ({ authenticated: true, linked: true }), loaded: () => true } }],
    });
    http = TestBed.inject(HttpTestingController);
  });

  it('asks for the consent the first time, and every health answer', async () => {
    const fixture = await render(null);
    const page = fixture.nativeElement as HTMLElement;
    click(page, '.choices label', 'Cardio');
    (page.querySelector('form') as HTMLFormElement).dispatchEvent(new Event('submit'));
    fixture.detectChanges();
    expect(page.querySelector('[role=alert]')!.textContent).toContain('answer every health question');

    page.querySelectorAll<HTMLInputElement>('.screening input[type=radio]').forEach((r, i) => { if (i % 2 === 1) r.click(); });
    (page.querySelector('form') as HTMLFormElement).dispatchEvent(new Event('submit'));
    fixture.detectChanges();
    expect(page.querySelector('[role=alert]')!.textContent).toContain('consent');
    http.expectNone(r => r.method === 'PUT');

    click(page, '.consent label');
    (page.querySelector('form') as HTMLFormElement).dispatchEvent(new Event('submit'));
    const put = http.expectOne(r => r.method === 'PUT');
    expect(put.request.body.consent).toBe(true);
    expect(put.request.body.goals).toEqual(['CARDIO']);
    expect(put.request.body.screening).toEqual({ CHEST_PAIN: false, DIZZINESS: false });
    put.flush({ ...kept, reviewed: false, review: null, version: 1 });
    await settle(fixture);
    expect(page.querySelector('.state')!.textContent).toContain('your coach will look at it');
  });

  it('shows the kept profile, reviewed, without asking the consent again', async () => {
    const page = (await render(kept)).nativeElement as HTMLElement;
    expect(page.querySelector('.state')!.textContent).toContain('Reviewed by your coach');
    expect(page.querySelector('.consent')).toBeNull();
    expect([...page.querySelectorAll<HTMLInputElement>('input[name=conditions]')].filter(c => c.checked).length).toBe(1);
    expect((page.querySelector('textarea[name=injuries]') as HTMLTextAreaElement).value).toBe('Meniscus');
  });

  it('sends to a doctor first on a yes', async () => {
    const fixture = await render(kept);
    const page = fixture.nativeElement as HTMLElement;
    (page.querySelector('.screening input[type=radio]') as HTMLInputElement).click();
    fixture.detectChanges();
    expect(page.querySelector('.is-warning')!.textContent).toContain('ask your doctor');
  });

  it('erases it once confirmed', async () => {
    const fixture = await render(kept);
    const page = fixture.nativeElement as HTMLElement;
    click(page, '.erase button', 'Erase my profile');
    fixture.detectChanges();
    http.expectNone(r => r.method === 'DELETE');
    click(page, '.erase button', 'Yes, erase it');
    http.expectOne(r => r.method === 'DELETE').flush(null);
    await settle(fixture);
    expect(page.querySelector('.erase')).toBeNull();
    expect(page.querySelector('.consent')).not.toBeNull();
  });

  it('tells how often one can train before sending, and keeps the answers', async () => {
    const fixture = await render(kept);
    const page = fixture.nativeElement as HTMLElement;
    const weekly = page.querySelector<HTMLInputElement>('input[name=sessionsPerWeek]')!;
    for (const [asked, sent] of [['20', false], ['0', false], ['2.5', false], ['14', true]] as const) {
      weekly.value = asked;
      weekly.dispatchEvent(new Event('input'));
      page.querySelector('form')!.dispatchEvent(new Event('submit'));
      fixture.detectChanges();
      if (sent) http.expectOne(r => r.method === 'PUT').flush(kept);
      else {
        expect(page.querySelector('footer [role=alert]')!.textContent).toBe('Between 1 and 14 sessions a week, please.');
        http.expectNone(r => r.method === 'PUT');
      }
      expect(weekly.value).toBe(asked);
    }
  });

  it('shows the length kept, whatever it is, and none when there is none', async () => {
    const length = async (minutesPerSession: number | null) => {
      const page = (await render({ ...kept, minutesPerSession })).nativeElement as HTMLElement;
      const select = page.querySelector<HTMLSelectElement>('select[name=minutesPerSession]')!;
      return [select.selectedOptions[0].textContent, select.options.length];
    };
    expect(await length(40)).toEqual(['40 minutes', 7]);
    expect(await length(60)).toEqual(['60 minutes', 6]);
    expect(await length(null)).toEqual(['—', 7]);
  });
});
