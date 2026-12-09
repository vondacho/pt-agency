import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';

import { FeesPage } from './fees-page';

describe('FeesPage', () => {
  it('shows what each business took and what the platform keeps, per currency', async () => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(FeesPage);
    fixture.detectChanges();
    const get = http.expectOne(r => r.url === '/api/fees');
    expect(get.request.params.get('from')?.endsWith('-01')).toBe(true);
    get.flush({ from: '2026-12-01', to: '2026-12-04', businesses: [
      { business: 'francois-marques', name: 'François Marques', currency: 'eur', payments: 1, amount: 8000, fees: 400, refunded: 0, feesBack: 0, netFees: 400 },
      { business: 'luisa-castaneda', name: 'Luisa Castañeda', currency: 'chf', payments: 2, amount: 25000, fees: 1250, refunded: 10000, feesBack: 500, netFees: 750 },
    ] });
    await fixture.whenStable();
    fixture.detectChanges();
    const page = fixture.nativeElement as HTMLElement;
    expect([...page.querySelectorAll('tbody tr td:first-child')].map(td => td.textContent)).toEqual(['François Marques', 'Luisa Castañeda']);
    const totals = page.querySelector('.totals')?.textContent?.replace(/\s+/g, ' ');
    expect(totals).toContain('7.50');
    expect(totals).toContain('4.00');
  });
});
