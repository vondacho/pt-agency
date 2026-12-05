import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';

import { AuthService } from '../auth/auth.service';
import { ProgramPage } from './program-page';
import { Program } from './programs.service';

describe('ProgramPage', () => {
  let http: HttpTestingController;

  const SQUAT = '70000000-0000-0000-0000-000000000001';
  const PLANK = '70000000-0000-0000-0000-000000000005';
  const program: Program = {
    id: 'p1', title: 'Strong back, 6 weeks', notes: 'Two sessions a week.', weeks: 6, start: '2026-12-01', updatedAt: '2026-12-01T10:00:00Z',
    sessions: [{ name: 'A — legs and core', notes: 'Warm up first.', blocks: [
      { exercise: SQUAT, sets: 3, reps: 10, load: '12 kg', tempo: '3-1-1', restSeconds: 90, notes: 'Heels down.' },
      { exercise: PLANK, sets: 3, seconds: 30, restSeconds: 60 },
      { exercise: 'gone', sets: 2, reps: 8 }] }],
    exercises: {
      [SQUAT]: { id: SQUAT, name: { en: 'Goblet squat', fr: 'Squat gobelet' }, instructions: { en: 'Hold the weight.\nSit back.' },
        videoUrl: 'https://youtu.be/abc', pictures: [{ name: '1.jpg' }] },
      [PLANK]: { id: PLANK, name: { en: 'Plank' } },
    },
  };

  async function settle(fixture: { detectChanges(): void }) {
    await new Promise(resolve => setTimeout(resolve));
    TestBed.tick();
    fixture.detectChanges();
  }

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting(),
        { provide: AuthService, useValue: { me: () => ({ authenticated: true, linked: true }), loaded: () => true } }],
    });
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  it('shows their programme, session by session, with what to do', async () => {
    const fixture = TestBed.createComponent(ProgramPage);
    fixture.detectChanges();
    http.expectOne('/api/me/programs').flush([program]);
    await settle(fixture);
    const page = fixture.nativeElement as HTMLElement;
    expect(page.querySelector('.program h2')?.textContent).toBe('Strong back, 6 weeks');
    expect(page.querySelector('.meta')?.textContent).toContain('6 weeks');
    const blocks = [...page.querySelectorAll('.block')];
    expect(blocks.map(b => b.querySelector('.name')?.textContent)).toEqual(['Goblet squat', 'Plank', 'Exercise no longer available']);
    expect(blocks.map(b => b.querySelector('.dose')?.textContent)).toEqual(['3 × 10', '3 × 30 s', '2 × 8']);
    expect(blocks[0].querySelector('.details')?.textContent).toContain('12 kg');
    expect(blocks[0].querySelector('.details')?.textContent).toContain('rest 90 s');
    expect([...blocks[0].querySelectorAll('.steps li')].map(li => li.textContent)).toEqual(['Hold the weight.', 'Sit back.']);
    expect(blocks[0].querySelector('img')?.getAttribute('src')).toBe(`/api/me/programs/exercises/${SQUAT}/pictures/1.jpg`);
    expect(blocks[0].querySelector<HTMLAnchorElement>('a[target="_blank"]')?.href).toBe('https://youtu.be/abc');
  });

  it('says when their coach has not given them one yet', async () => {
    const fixture = TestBed.createComponent(ProgramPage);
    fixture.detectChanges();
    http.expectOne('/api/me/programs').flush([]);
    await settle(fixture);
    expect((fixture.nativeElement as HTMLElement).querySelector('.notice')?.textContent).toContain('not given you a programme yet');
  });
});
