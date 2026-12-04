import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';

import { ptaRequestHeader } from './api';
import { App } from './app';

describe('App', () => {
  let http: HttpTestingController;

  async function render(me: { name: string; staff: boolean; business?: { id: string; name: string } }, pending = 0) {
    const fixture = TestBed.createComponent(App);
    fixture.detectChanges();
    http.expectOne('/api/me').flush(me);
    http.match('/api/subscription-requests').forEach(r => r.flush(Array.from({ length: pending }, (_, i) => ({ id: `r${i}` }))));
    await fixture.whenStable();
    fixture.detectChanges();
    return fixture.nativeElement as HTMLElement;
  }

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideRouter([]), provideHttpClient(withInterceptors([ptaRequestHeader])), provideHttpClientTesting()],
    });
    http = TestBed.inject(HttpTestingController);
  });

  it('offers the staff the five areas, with the number of requests waiting', async () => {
    const page = await render({ name: 'Dana Weber', staff: true }, 2);
    expect([...page.querySelectorAll('.main-nav a')].map(a => a.textContent?.replace(/\s+/g, ' ').trim()))
      .toEqual(['Articles', 'Requests 2', 'Customers', 'Sessions', 'Payments']);
    expect(page.querySelector('.account .me')?.textContent).toBe('Dana Weber');
    expect(page.querySelector('.no-access')).toBeNull();
  });

  it('names the business whose back office it is', async () => {
    const page = await render({ name: 'Dana Weber', staff: true, business: { id: 'luisa-castaneda', name: 'Luisa Castañeda' } });
    expect(page.querySelector('.brand-name')?.textContent).toContain('Luisa Castañeda');
    expect(page.querySelector('.logo')?.textContent?.trim()).toBe('LC');
    expect(document.title).toBe('Back office · Luisa Castañeda');
  });

  it('tells someone who is not staff they have no access', async () => {
    const page = await render({ name: 'Alice Martin', staff: false });
    expect(page.querySelector('.no-access h1')?.textContent).toBe('No access to the back office');
    expect(page.querySelector('.main-nav')).toBeNull();
  });
});
