import { provideRouter } from '@angular/router';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';

import { Exercise, Vocabulary } from './library.service';
import { LibraryPage } from './library-page';

describe('LibraryPage', () => {
  let http: HttpTestingController;

  const vocabulary: Vocabulary = {
    levels: ['BEGINNER', 'INTERMEDIATE', 'ADVANCED'], muscles: ['CORE', 'BACK'], patterns: ['SQUAT'],
    equipment: ['NONE', 'MAT'], goals: ['CARDIO'], contraindications: ['KNEE'],
    visibilities: ['PRIVATE', 'SHARED', 'FOR_SALE'], languages: ['fr', 'en'],
  };
  const squat: Exercise = {
    id: '70000000-0000-0000-0000-000000000001', name: { en: 'Goblet squat', fr: 'Squat goblet' }, description: {},
    instructions: {}, videoUrl: 'https://youtu.be/MeIiIdhvXT4', level: 'BEGINNER', muscles: ['CORE'], patterns: ['SQUAT'],
    equipment: ['NONE'], goals: [], contraindications: ['KNEE'], visibility: 'SHARED', author: 'lea',
    pictures: [{ name: 'a.png', contentType: 'image/png', size: 10 }], updatedAt: '2026-12-01T00:00:00Z',
  };

  async function render(list: Exercise[]) {
    const fixture = TestBed.createComponent(LibraryPage);
    fixture.detectChanges();
    http.expectOne('/api/library/vocabulary').flush(vocabulary);
    http.expectOne('/api/library/exercises').flush(list);
    await fixture.whenStable();
    fixture.detectChanges();
    return fixture;
  }

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()] });
    http = TestBed.inject(HttpTestingController);
  });

  it('shows the exercises with their picture, level and contraindications', async () => {
    const page = (await render([squat])).nativeElement as HTMLElement;
    const card = page.querySelector('.exercise-card')!;
    expect(card.querySelector('img')!.getAttribute('src')).toBe('/api/library/exercises/70000000-0000-0000-0000-000000000001/pictures/a.png');
    expect(card.textContent).toContain('Beginner');
    expect(card.textContent).toContain('Shared');
    expect(card.querySelector('.contra')!.textContent).toContain('Knee');
  });

  it('shows another business\'s exercise it uses as theirs, read only, and stops using it', async () => {
    const pushUp: Exercise = { ...squat, id: 'p1', name: { en: 'Push-up' }, owner: 'fabien-gerard', ownerName: 'Fabien Gérard' };
    const copy: Exercise = { ...squat, id: 'c1', name: { en: 'Plank' }, visibility: 'PRIVATE', copiedFrom: 'fabien-gerard', copiedFromName: 'Fabien Gérard' };
    const fixture = await render([pushUp, copy]);
    const page = fixture.nativeElement as HTMLElement;
    const [used, copied] = [...page.querySelectorAll<HTMLElement>('.exercise-card')];
    expect(used.querySelector('.badges')?.textContent).toContain('From Fabien Gérard');
    expect(used.querySelector('.badges')?.textContent).not.toContain('Shared');
    expect(copied.textContent).toContain('Copied from Fabien Gérard');

    [...used.querySelectorAll<HTMLButtonElement>('button')].find(b => b.textContent?.includes('Stop using it'))!.click();
    const stop = http.expectOne('/api/library/exercises/p1');
    expect(stop.request.method).toBe('DELETE');
    stop.flush(null);
    await new Promise(r => setTimeout(r));
    http.expectOne('/api/library/exercises').flush([copy]);
  });

  it('shows an exercise bought in a pack as bought, kept in the library', async () => {
    const swing: Exercise = { ...squat, id: 'b1', name: { en: 'Kettlebell swing' }, visibility: 'FOR_SALE', owner: 'fabien-gerard', ownerName: 'Fabien Gérard', licensed: true };
    const card = (await render([swing])).nativeElement.querySelector('.exercise-card') as HTMLElement;
    expect(card.querySelector('.badges')?.textContent).toContain('Bought');
    expect([...card.querySelectorAll('button')].some(b => b.textContent?.includes('Stop using it'))).toBe(false);
  });

  it('reads another business\'s exercise in full, in the coach\'s language when written in it', async () => {
    const theirs: Exercise = { ...squat, owner: 'fabien-gerard', ownerName: 'Fabien Gérard', description: { fr: 'Avec un poids.' }, instructions: { en: 'Sit back\n\nStand up' } };
    const fixture = await render([theirs]);
    const page = fixture.nativeElement as HTMLElement;
    const open = () => { page.querySelector<HTMLButtonElement>('.exercise-open')!.click(); fixture.detectChanges(); };
    open();
    const reading = page.querySelector('.exercise-reading')!;
    expect(reading.querySelector('h2')?.textContent).toBe('Goblet squat');
    expect(reading.querySelector('p[lang=fr]')?.textContent).toBe('Avec un poids.');
    expect([...reading.querySelectorAll('ol li')].map(l => l.textContent)).toEqual(['Sit back', 'Stand up']);
    expect(reading.querySelector('a[data-video]')?.getAttribute('rel')).toBe('noopener noreferrer');
    expect(page.querySelector('input, textarea, select')).toBeNull();
    [...page.querySelectorAll<HTMLButtonElement>('button')].find(b => b.textContent?.includes('Back to the library'))!.click();
    fixture.detectChanges();
    expect(page.querySelectorAll('.exercise-card')).toHaveLength(1);
  });

  it('opens no video but a site\'s', async () => {
    const fixture = await render([{ ...squat, owner: 'fabien-gerard', videoUrl: 'javascript:alert(1)' }]);
    const page = fixture.nativeElement as HTMLElement;
    page.querySelector<HTMLButtonElement>('.exercise-open')!.click();
    fixture.detectChanges();
    expect(page.querySelector('.exercise-reading')).toBeTruthy();
    expect(page.querySelector('a[data-video]')).toBeNull();
  });

  it('shows the last search\'s exercises, whichever answers last', async () => {
    const fixture = await render([squat]);
    const page = fixture.nativeElement as HTMLElement;
    const field = page.querySelector<HTMLInputElement>('[name=q]')!;
    const type = (value: string) => { field.value = value; field.dispatchEvent(new Event('input')); };
    type('pla');
    type('plank');
    const [first, last] = http.match(r => r.url === '/api/library/exercises');
    last.flush([{ ...squat, name: { en: 'Plank' } }]);
    first.flush([squat, squat]);
    await fixture.whenStable();
    fixture.detectChanges();
    expect([...page.querySelectorAll('.exercise-name')].map(n => n.textContent)).toEqual(['Plank']);
  });

  it('asks for the words again when they could not be read', async () => {
    const fixture = TestBed.createComponent(LibraryPage);
    const page = fixture.nativeElement as HTMLElement;
    const settle = async () => { await new Promise(r => setTimeout(r)); fixture.detectChanges(); };
    fixture.detectChanges();
    http.expectOne('/api/library/vocabulary').flush(null, { status: 502, statusText: 'Bad Gateway' });
    http.expectOne('/api/library/exercises').flush([squat]);
    await settle();
    expect(page.querySelectorAll('.exercise-card')).toHaveLength(1);
    expect(page.querySelector('.library-search')).toBeNull();
    [...page.querySelectorAll<HTMLButtonElement>('button')].find(b => b.textContent === 'Try again')!.click();
    http.expectOne('/api/library/vocabulary').flush(vocabulary);
    await settle();
    expect(page.querySelector('.library-search')).toBeTruthy();
    expect(page.querySelector('[role=alert]')).toBeNull();
  });

  it('searches by the equipment there is', async () => {
    const fixture = await render([squat]);
    const mat = [...(fixture.nativeElement as HTMLElement).querySelectorAll<HTMLLabelElement>('.library-search .tags label')]
      .find(l => l.textContent!.includes('Mat'))!.querySelector('input')!;
    mat.checked = true;
    mat.dispatchEvent(new Event('change'));
    const call = http.expectOne(r => r.url === '/api/library/exercises');
    expect(call.request.params.getAll('equipment')).toEqual(['MAT']);
    call.flush([]);
    await fixture.whenStable();
    fixture.detectChanges();
    expect((fixture.nativeElement as HTMLElement).querySelector('.empty')!.textContent).toContain('No exercise matches');
  });

  it('writes a new exercise in the chosen language', async () => {
    const fixture = await render([]);
    const page = fixture.nativeElement as HTMLElement;
    (page.querySelector('.page-head button.is-primary') as HTMLButtonElement).click();
    fixture.detectChanges();
    const fr = [...page.querySelectorAll<HTMLButtonElement>('.writing .lang')].find(b => b.textContent!.includes('FR'))!;
    fr.click();
    fixture.detectChanges();
    const name = page.querySelector('input[name=name]') as HTMLInputElement;
    name.value = 'Fente';
    name.dispatchEvent(new Event('input'));
    (page.querySelector('form.exercise-editor') as HTMLFormElement).dispatchEvent(new Event('submit'));
    const call = http.expectOne(r => r.method === 'POST' && r.url === '/api/library/exercises');
    expect(call.request.body.name).toEqual({ fr: 'Fente' });
    expect(call.request.body.equipment).toEqual(['NONE']);
    call.flush({ ...squat, id: 'new', name: { fr: 'Fente' }, pictures: [] });
    await fixture.whenStable();
    http.expectOne('/api/library/exercises').flush([]);
    fixture.detectChanges();
    expect(page.querySelector('[role=status]')!.textContent).toContain('Saved');
    expect(page.querySelector('input[type=file]')).not.toBeNull();
  });

  it('refuses an exercise without a name', async () => {
    const fixture = await render([]);
    const page = fixture.nativeElement as HTMLElement;
    (page.querySelector('.page-head button.is-primary') as HTMLButtonElement).click();
    fixture.detectChanges();
    (page.querySelector('form.exercise-editor') as HTMLFormElement).dispatchEvent(new Event('submit'));
    fixture.detectChanges();
    http.expectNone(r => r.method === 'POST');
    expect(page.querySelector('[role=alert]')!.textContent).toContain('Give the exercise a name');
  });

  it('removes an exercise once confirmed', async () => {
    const fixture = await render([squat]);
    const page = fixture.nativeElement as HTMLElement;
    (page.querySelector('.exercise-open') as HTMLButtonElement).click();
    fixture.detectChanges();
    const button = (label: string) => [...page.querySelectorAll<HTMLButtonElement>('.actions .button')].find(b => b.textContent!.includes(label))!;
    button('Remove the exercise').click();
    fixture.detectChanges();
    http.expectNone(r => r.method === 'DELETE');
    button('Yes, remove it').click();
    http.expectOne(r => r.method === 'DELETE' && r.url === `/api/library/exercises/${squat.id}`).flush(null);
    await fixture.whenStable();
    http.expectOne('/api/library/exercises').flush([]);
    fixture.detectChanges();
    expect(page.querySelector('form.exercise-editor')).toBeNull();
  });
});
