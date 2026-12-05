import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { ActivatedRoute, convertToParamMap, provideRouter } from '@angular/router';

import { AuthService } from '../auth/auth.service';
import { MarketplacePage } from './marketplace-page';
import { Offer, Pack } from './marketplace.service';

describe('MarketplacePage', () => {
  let http: HttpTestingController;

  const strength: Pack = { id: 'p1', title: { en: 'Strength basics' }, description: {}, exercises: ['e2'], price: 29, currency: 'EUR', status: 'PUBLISHED', updatedAt: '' };
  const latin: Offer = {
    id: 'p2', title: { en: 'Latin cardio' }, description: { en: 'Dance steps.' }, exercises: ['e13'], price: 19, currency: 'CHF', status: 'PUBLISHED',
    updatedAt: '', seller: 'luisa-castaneda', sellerName: 'Luisa Castañeda', items: [{ id: 'e13', name: { en: 'Reggaeton squat jump' }, level: 'INTERMEDIATE' }], held: false,
  };

  async function settle(fixture: { detectChanges(): void }) {
    await new Promise(r => setTimeout(r));
    TestBed.tick();
    fixture.detectChanges();
  }

  function render(query: Record<string, string> = {}) {
    TestBed.configureTestingModule({
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting(),
        { provide: ActivatedRoute, useValue: { snapshot: { queryParamMap: convertToParamMap(query) } } },
        { provide: AuthService, useValue: { owner: signal(true), currency: signal('EUR') } }],
    });
    http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(MarketplacePage);
    fixture.detectChanges();
    return fixture;
  }

  function lists(packs: Pack[], offers: Offer[]) {
    http.expectOne('/api/marketplace/packs').flush(packs);
    http.expectOne('/api/marketplace/exercises').flush([{ id: 'e2', name: { en: 'Romanian deadlift' }, level: 'INTERMEDIATE' }, { id: 'e6', name: { en: 'Kettlebell swing' }, level: 'INTERMEDIATE' }]);
    http.expectOne('/api/marketplace/sales').flush([{ buyer: 'luisa-castaneda', buyerName: 'Luisa Castañeda', pack: 'p1', title: { en: 'Strength basics' }, exercises: 1, at: '2026-12-05T10:00:00Z' }]);
    http.expectOne('/api/marketplace/offers').flush(offers);
    http.expectOne('/api/marketplace/licences').flush([]);
  }

  it('shows what the business sells and who bought it, and what others sell', async () => {
    const fixture = render();
    lists([strength], [latin]);
    await settle(fixture);
    const page = fixture.nativeElement as HTMLElement;
    expect(page.querySelector('.pack strong')?.textContent).toBe('Strength basics');
    expect(page.querySelector('.pack .badge')?.textContent).toBe('Published');
    expect(page.querySelector('.sales li')?.textContent).toContain('Luisa Castañeda bought “Strength basics”');
    const offer = page.querySelector('.offer')!;
    expect(offer.textContent).toContain('by Luisa Castañeda');
    expect(offer.querySelector('.items li')?.textContent).toBe('Reggaeton squat jump');
    expect(offer.querySelector('button')?.textContent).toContain('Buy for');
  });

  it('writes a pack of the business\'s exercises for sale and publishes it', async () => {
    const fixture = render();
    lists([], []);
    await settle(fixture);
    const page = fixture.nativeElement as HTMLElement;
    [...page.querySelectorAll<HTMLButtonElement>('button')].find(b => b.textContent?.includes('New pack'))!.click();
    fixture.detectChanges();
    const title = page.querySelector<HTMLInputElement>('input[name="title"]')!;
    title.value = 'Strength basics';
    title.dispatchEvent(new Event('input'));
    const price = page.querySelector<HTMLInputElement>('input[name="price"]')!;
    price.value = '29';
    price.dispatchEvent(new Event('input'));
    page.querySelector<HTMLInputElement>('.pack-editor input[type="checkbox"]')!.click();
    fixture.detectChanges();
    [...page.querySelectorAll<HTMLButtonElement>('.pack-editor button')].find(b => b.textContent?.includes('Publish'))!.click();
    const create = http.expectOne('/api/marketplace/packs');
    expect(create.request.method).toBe('POST');
    expect(create.request.body).toEqual({ title: { en: 'Strength basics' }, description: {}, exercises: ['e2'], price: 29, status: 'PUBLISHED' });
    create.flush({ ...strength });
    await settle(fixture);
    lists([strength], []);
    await settle(fixture);
    expect(page.querySelector('.pack-editor')).toBeNull();
  });

  it('follows a pack bought, back from the checkout', async () => {
    const fixture = render({ order: 'o1', seller: 'luisa-castaneda' });
    lists([], [{ ...latin, held: true }]);
    http.expectOne(r => r.url === '/api/marketplace/orders/o1' && r.params.get('seller') === 'luisa-castaneda')
      .flush({ id: 'o1', status: 'ACTIVATED', articleName: 'Latin cardio', amount: 1900, currency: 'chf' });
    await settle(fixture);
    lists([], [{ ...latin, held: true }]);
    await settle(fixture);
    const page = fixture.nativeElement as HTMLElement;
    expect(page.querySelector('[role="status"]')?.textContent).toContain('“Latin cardio” is yours');
    expect(page.querySelector('.offer .badge')?.textContent).toBe('Packs you hold');
  });
});
