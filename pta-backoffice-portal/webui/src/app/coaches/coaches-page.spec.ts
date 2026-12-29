import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';

import { configure } from '../i18n/i18n';
import { CoachesPage } from './coaches-page';

const settle = async () => { for (let i = 0; i < 5; i++) await new Promise(r => setTimeout(r)); };

describe('CoachesPage', () => {
  async function open(ratings: object | null) {
    configure(null, 'en');
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])] });
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(CoachesPage);
    const show = async () => { await settle(); fixture.detectChanges(); };
    fixture.detectChanges();
    await show();
    http.expectOne('/api/instructors').flush([{ id: 'i1', name: 'Marco' }]);
    http.expectOne(r => r.url === '/api/articles').flush([{ id: 'yoga', name: 'Yoga' }, { id: 'hiit', name: 'HIIT' }]);
    const request = http.expectOne('/api/ratings');
    if (ratings) request.flush(ratings);
    else request.flush(null, { status: 502, statusText: 'Bad Gateway' });
    await show();
    return { http, show, page: fixture.nativeElement as HTMLElement };
  }

  it('saves what was changed, and keeps the rest', async () => {
    const { http, show, page } = await open([{ instructor: 'i1', scores: { yoga: 4, hiit: 2, gone: 5 } }]);
    const [yoga, hiit] = page.querySelectorAll('select');
    const save = page.querySelector('button')!;
    expect([yoga.value, hiit.value, save.disabled]).toEqual(['4', '2', true]);
    for (const [select, value] of [[yoga, '5'], [hiit, '0']] as const) {
      select.value = value;
      select.dispatchEvent(new Event('change'));
    }
    await show();
    save.click();
    const put = http.expectOne('/api/instructors/i1/ratings');
    expect(put.request.body).toEqual({ scores: { yoga: 5, gone: 5 } });
    put.flush({ instructor: 'i1', scores: { yoga: 5, gone: 5 } });
    await show();
    expect(page.querySelector('[role=status]')?.textContent).toContain('Marco');
    expect([yoga.value, hiit.value, save.disabled]).toEqual(['5', '0', true]);
  });

  it('cannot be changed while the saved ratings are unknown', async () => {
    const { page } = await open(null);
    expect(page.querySelector('[role=alert]')).not.toBeNull();
    expect(page.querySelector('select')).toBeNull();
  });
});
