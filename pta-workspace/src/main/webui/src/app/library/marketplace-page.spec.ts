import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';

import { Offer, Vocabulary } from './library.service';
import { MarketplacePage } from './marketplace-page';

describe('MarketplacePage', () => {
  let http: HttpTestingController;

  const vocabulary: Vocabulary = {
    levels: ['BEGINNER'], muscles: ['CHEST'], patterns: [], equipment: ['NONE'], goals: ['STRENGTH'], contraindications: ['WRIST'],
    visibilities: ['PRIVATE', 'SHARED', 'FOR_SALE'], languages: ['en'],
  };
  const pushUp: Offer = {
    id: 'p1', name: { en: 'Push-up' }, description: { en: 'The classic.' }, instructions: {}, videoUrl: null, level: 'BEGINNER',
    muscles: ['CHEST'], patterns: [], equipment: ['NONE'], goals: ['STRENGTH'], contraindications: ['WRIST'], visibility: 'SHARED',
    author: 'francois', pictures: [{ name: 'a.jpg', contentType: 'image/jpeg', size: 10 }], updatedAt: '',
    owner: 'francois-marques', ownerName: 'François Marques', used: false, copied: false,
  };

  async function settle(fixture: { detectChanges(): void }) {
    await new Promise(r => setTimeout(r));
    TestBed.tick();
    fixture.detectChanges();
  }

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()] });
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  it('offers what other businesses share, to use as it is or to copy', async () => {
    const fixture = TestBed.createComponent(MarketplacePage);
    fixture.detectChanges();
    http.expectOne('/api/library/vocabulary').flush(vocabulary);
    http.expectOne('/api/marketplace').flush([pushUp]);
    await settle(fixture);
    const page = fixture.nativeElement as HTMLElement;
    const card = page.querySelector('.offer')!;
    expect(card.querySelector('.exercise-name')?.textContent).toBe('Push-up');
    expect(card.textContent).toContain('From François Marques');
    expect(card.querySelector('img')?.getAttribute('src')).toBe('/api/marketplace/p1/pictures/a.jpg');

    [...card.querySelectorAll<HTMLButtonElement>('button')].find(b => b.textContent?.includes('Use it as it is'))!.click();
    http.expectOne(r => r.url === '/api/marketplace/p1/use' && r.method === 'POST').flush({ ...pushUp });
    await settle(fixture);
    http.expectOne('/api/marketplace').flush([{ ...pushUp, used: true }]);
    await settle(fixture);
    expect(page.querySelector('[role="status"]')?.textContent).toContain('Push-up is in your library.');
    expect(page.querySelector('.offer')?.textContent).toContain('In your library');
    expect(page.querySelector('.offer')?.textContent).not.toContain('Use it as it is');

    [...page.querySelectorAll<HTMLButtonElement>('.offer button')].find(b => b.textContent?.includes('Copy to my library'))!.click();
    http.expectOne(r => r.url === '/api/marketplace/p1/copy' && r.method === 'POST').flush({ ...pushUp, id: 'c1' });
    await settle(fixture);
    http.expectOne('/api/marketplace').flush([{ ...pushUp, used: true, copied: true }]);
    await settle(fixture);
    expect(page.querySelector('.offer')?.textContent).toContain('Your library holds a copy of it.');
  });
});
