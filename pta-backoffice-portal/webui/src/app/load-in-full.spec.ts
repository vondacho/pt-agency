import { Component, DOCUMENT } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter, Router, withNavigationErrorHandler } from '@angular/router';

import { loadInFull } from './load-in-full';

@Component({ template: '' })
class Page {}

describe('loadInFull', () => {
  const assign = vi.fn();
  let router: Router;

  beforeEach(() => {
    assign.mockReset();
    TestBed.configureTestingModule({
      providers: [
        provideRouter([
          { path: 'requests', component: Page },
          { path: 'gone', loadComponent: () => Promise.reject(new TypeError('Failed to fetch dynamically imported module')) },
        ], withNavigationErrorHandler(loadInFull)),
        { provide: DOCUMENT, useValue: new Proxy(document, {
          get: (doc, key) => {
            if (key === 'location') return { assign };
            const value = Reflect.get(doc, key, doc);
            return typeof value === 'function' ? value.bind(doc) : value;
          },
        }) },
      ],
    });
    router = TestBed.inject(Router);
  });

  it('loads in full a page whose files are gone', async () => {
    await router.navigateByUrl('/requests');
    await router.navigateByUrl('/gone?day=1').catch(() => undefined);
    expect(assign).toHaveBeenCalledExactlyOnceWith('/gone?day=1');
  });

  it('does not load the first page again and again', async () => {
    await router.navigateByUrl('/gone').catch(() => undefined);
    expect(assign).not.toHaveBeenCalled();
  });
});
