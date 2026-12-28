import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';

import { AuthService } from '../auth/auth.service';
import { LibraryPage } from './library-page';

describe('LibraryPage', () => {
  async function open(answer: unknown) {
    TestBed.configureTestingModule({
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting(),
        { provide: AuthService, useValue: { me: signal({ authenticated: true, linked: true }), loaded: signal(true) } }],
    });
    const fixture = TestBed.createComponent(LibraryPage);
    fixture.detectChanges();
    TestBed.inject(HttpTestingController).expectOne('/api/me/library').flush(answer as object);
    await fixture.whenStable();
    fixture.detectChanges();
    return fixture.nativeElement as HTMLElement;
  }

  it('plays sounds and videos, opens the rest, and explains the exercises', async () => {
    const page = await open({
      products: [{ id: 'd1', name: 'Warm-up', boughtAt: '2026-12-27T09:00:00Z', contents: [
        { id: 'c1', title: 'Plan', contentType: 'application/pdf', size: 9 }, { id: 'c2', title: 'Breath', contentType: 'audio/mpeg', size: 9 },
        { id: 'c3', title: 'Steps', contentType: 'video/mp4', size: 9 }, { id: 'c4', title: 'Class', url: 'https://vimeo.com/1' }] }],
      packs: [{ id: 'k1', title: { en: 'At home' }, boughtAt: '2026-12-26T09:00:00Z', exercises: [
        { id: 'e1', name: { en: 'Squat' }, instructions: { en: 'Down\nUp' }, pictures: [{ name: '1.jpg' }] }] }],
    });
    expect([...page.querySelectorAll('.content a')].map(a => a.getAttribute('href'))).toEqual([
      '/api/me/library/products/d1/files/c1', '/api/me/library/products/d1/files/c2', '/api/me/library/products/d1/files/c3', 'https://vimeo.com/1']);
    expect(page.querySelector('audio')?.getAttribute('src')).toBe('/api/me/library/products/d1/files/c2');
    expect(page.querySelector('video')?.getAttribute('src')).toBe('/api/me/library/products/d1/files/c3');
    const pack = page.querySelector('[data-pack=k1]')!;
    expect([...pack.querySelectorAll('.steps li')].map(li => li.textContent)).toEqual(['Down', 'Up']);
    expect(pack.querySelector('img')?.getAttribute('src')).toBe('/api/me/library/exercises/e1/pictures/1.jpg');
  });

  it('leads to the shop when nothing was bought', async () => {
    const page = await open({ products: [], packs: [] });
    expect(page.querySelector('.notice a')?.getAttribute('href')).toBe('/shop');
  });

  it('says what cannot be read, not that nothing was bought', async () => {
    const page = await open({ products: [], packs: [], missing: ['packs'] });
    expect(page.querySelector('[role=alert]')?.textContent).toContain('Your exercise packs cannot be read for now.');
    expect(page.querySelector('[role=alert]')?.textContent).not.toContain('videos and files');
    expect(page.querySelector('a[href="/shop"]')).toBeNull();
  });
});
