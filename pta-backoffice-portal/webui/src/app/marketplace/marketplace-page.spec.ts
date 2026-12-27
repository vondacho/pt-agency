import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { ActivatedRoute, convertToParamMap, provideRouter } from '@angular/router';

import { AuthService } from '../auth/auth.service';
import { MarketplacePage } from './marketplace-page';
import { Offer, Pack, Selling } from './marketplace.service';

describe('MarketplacePage', () => {
  let http: HttpTestingController;

  const strength: Pack = { id: 'p1', title: { en: 'Strength basics' }, description: {}, exercises: ['e2'], price: 29, currency: 'EUR', status: 'PUBLISHED', updatedAt: '' };
  const latin: Offer = {
    id: 'p2', title: { en: 'Latin cardio' }, description: { en: 'Dance steps.' }, exercises: ['e13'], price: 19, currency: 'CHF', status: 'PUBLISHED',
    updatedAt: '', seller: 'luisa-castaneda', sellerName: 'Luisa Castañeda', items: [{ id: 'e13', name: { en: 'Reggaeton squat jump' }, level: 'INTERMEDIATE' }], held: false,
  };

  const strengthSold: Selling = { kind: 'EXERCISES', id: 'p1', names: { en: 'Strength basics' }, count: 1, soldOut: false, clients: { on: false }, businesses: { on: true, price: 29 } };
  const bottle: Selling = { kind: 'PRODUCT', id: 'a1', article: 'a1', name: 'Gourde', names: { en: 'Bottle' }, count: 0, soldOut: false, clients: { on: true, price: 24 }, businesses: { on: false } };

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

  function selling(items: Selling[], packs: Pack[] = []) {
    http.expectOne('/api/marketplace/selling').flush(items);
    http.expectOne('/api/marketplace/packs').flush(packs);
    http.expectOne('/api/marketplace/exercises').flush([{ id: 'e2', name: { en: 'Romanian deadlift' }, level: 'INTERMEDIATE' }, { id: 'e6', name: { en: 'Kettlebell swing' }, level: 'INTERMEDIATE' }]);
    http.expectOne('/api/marketplace/sales').flush([{ order: 'o9', buyer: 'luisa-castaneda', buyerName: 'Luisa Castañeda', names: { en: 'Strength basics' }, at: '2026-12-05T10:00:00Z' }]);
  }

  function market(offers: Offer[] = [], products: object[] = [], purchases: object[] = []) {
    http.expectOne('/api/marketplace/offers').flush(offers);
    http.expectOne('/api/marketplace/products').flush(products);
    http.expectOne('/api/marketplace/licences').flush([]);
    http.expectOne('/api/marketplace/purchases').flush(purchases);
  }

  const text = (e: Element | null | undefined) => e?.textContent?.replace(/\s+/g, ' ').trim();

  it('shows what the business sells to each audience, who bought it, and what others sell', async () => {
    const fixture = render();
    selling([strengthSold, bottle], [strength]);
    market([latin], [{ kind: 'PRODUCT', id: 'a7', seller: 'luisa-castaneda', sellerName: 'Luisa Castañeda', name: 'T-shirt', names: {}, descriptions: {}, price: 20, currency: 'CHF', soldOut: true, holds: [], held: false },
      { kind: 'DIGITAL', id: 'a8', seller: 'luisa-castaneda', name: 'Vidéo', names: { en: 'Video' }, descriptions: {}, price: 40, currency: 'CHF', soldOut: false, holds: ['Warm-up'], held: false }]);
    await settle(fixture);
    const page = fixture.nativeElement as HTMLElement;
    const row = (id: string) => page.querySelector(`[data-selling] [data-item=${id}]`)!;
    expect([text(row('p1').querySelector('strong')), text(row('p1').querySelector('[data-clients]')), text(row('p1').querySelector('[data-businesses]'))]).toEqual(['Strength basics', 'Not on sale', '€29.00']);
    expect([text(row('a1').querySelector('strong')), text(row('a1').querySelector('[data-clients]')), text(row('a1').querySelector('[data-businesses]'))]).toEqual(['Bottle', '€24.00', 'Not on sale']);
    expect(row('a1').querySelector('a')?.getAttribute('href')).toBe('/articles/a1');
    expect(page.querySelector('.sales li')?.textContent).toContain('Luisa Castañeda bought “Strength basics”');

    const offers = [...page.querySelectorAll('.offer')];
    expect(offers.map(o => text(o.querySelector('strong')))).toEqual(['Latin cardio', 'Video', 'T-shirt']);
    expect(offers.map(o => text(o.querySelector('.items li')))).toEqual(['Reggaeton squat jump', 'Warm-up', undefined]);
    expect(offers[2].querySelector('button')).toBeNull(); // sold out
    const leave = vi.spyOn(fixture.componentInstance as unknown as { go(url: string): void }, 'go').mockImplementation(() => {});
    offers[1].querySelector('button')!.click();
    http.expectOne(r => r.url === '/api/marketplace/products/a8/buy').flush({ url: 'https://checkout.stripe.test/1' });
    await settle(fixture);
    expect(leave).toHaveBeenCalledWith('https://checkout.stripe.test/1');
  });

  it('offers a product to other businesses at a price of its own', async () => {
    const fixture = render();
    selling([bottle]);
    market();
    await settle(fixture);
    const page = fixture.nativeElement as HTMLElement;
    page.querySelector<HTMLButtonElement>('[data-offer]')!.click();
    fixture.detectChanges();
    page.querySelector<HTMLInputElement>('input[name=businesses]')!.click();
    fixture.detectChanges();
    const submit = () => page.querySelector('.offering')!.dispatchEvent(new Event('submit'));
    submit();
    fixture.detectChanges();
    http.expectNone('/api/marketplace/selling/PRODUCT/a1');
    expect(text(page.querySelector('[role=alert]'))).toBe('Give a price for each offer on sale.');
    const price = page.querySelector<HTMLInputElement>('input[name=businessesPrice]')!;
    price.value = '16.5';
    price.dispatchEvent(new Event('input'));
    submit();
    const sent = http.expectOne('/api/marketplace/selling/PRODUCT/a1');
    expect([sent.request.method, sent.request.body]).toEqual(['PUT', { clients: { on: true, price: 24 }, businesses: { on: true, price: 16.5 } }]);
    sent.flush(null);
    await settle(fixture);
    selling([{ ...bottle, businesses: { on: true, price: 16.5 } }]);
    await settle(fixture);
    expect(page.querySelector('.offering')).toBeNull();
    expect(text(page.querySelector('[data-businesses]'))).toBe('€16.50');
  });

  it("writes a pack of the business's exercises, then asks to whom it is offered", async () => {
    const fixture = render();
    selling([]);
    market();
    await settle(fixture);
    const page = fixture.nativeElement as HTMLElement;
    [...page.querySelectorAll<HTMLButtonElement>('button')].find(b => b.textContent?.includes('New pack'))!.click();
    fixture.detectChanges();
    const title = page.querySelector<HTMLInputElement>('input[name="title"]')!;
    title.value = 'Strength basics';
    title.dispatchEvent(new Event('input'));
    page.querySelector<HTMLInputElement>('.pack-editor input[type="checkbox"]')!.click();
    page.querySelector('.pack-editor')!.dispatchEvent(new Event('submit'));
    const create = http.expectOne('/api/marketplace/packs');
    expect(create.request.body).toEqual({ title: { en: 'Strength basics' }, description: {}, exercises: ['e2'], price: null, status: 'DRAFT' });
    create.flush({ ...strength, status: 'DRAFT' });
    await settle(fixture);
    selling([{ ...strengthSold, businesses: { on: false } }], [strength]);
    await settle(fixture);
    expect(page.querySelector('.pack-editor')).toBeNull();
    expect(page.querySelectorAll('.offering input[type=checkbox]')).toHaveLength(2);
  });

  it('follows what was bought, then says where to collect or open it', async () => {
    const fixture = render({ order: 'o1', seller: 'luisa-castaneda' });
    selling([]);
    market();
    http.expectOne(r => r.url === '/api/marketplace/orders/o1' && r.params.get('seller') === 'luisa-castaneda')
      .flush({ id: 'o1', status: 'ACTIVATED', articleName: 'Gourde', amount: 1600, currency: 'chf', product: true });
    await settle(fixture);
    const bought = { seller: 'luisa-castaneda', sellerName: 'Luisa Castañeda', names: {}, at: '2026-12-27T09:00:00Z', contents: [], venues: [] };
    market([{ ...latin, held: true }], [], [{ ...bought, order: 'o1', article: 'a7', kind: 'PRODUCT', name: 'Gourde', venues: [{ name: 'Studio Luisa', address: 'Rue 1, Genève' }] },
      { ...bought, order: 'o2', article: 'a8', kind: 'DIGITAL', name: 'Vidéo', contents: [{ id: 'c1', title: 'Plan' }, { id: 'c2', title: 'Class', url: 'https://vimeo.com/1' }] }]);
    await settle(fixture);
    const page = fixture.nativeElement as HTMLElement;
    expect(text(page.querySelector('[role="status"]'))).toBe('“Gourde” is paid: collect it at the seller’s studio.');
    expect(text(page.querySelector('.offer .badge'))).toBe('You have it');
    expect(text(page.querySelector('[data-purchase=o1]'))).toContain('Studio Luisa, Rue 1, Genève');
    expect([...page.querySelectorAll('[data-purchase=o2] a')].map(a => a.getAttribute('href'))).toEqual(['/api/marketplace/purchases/a8/files/c1', 'https://vimeo.com/1']);
  });
});
