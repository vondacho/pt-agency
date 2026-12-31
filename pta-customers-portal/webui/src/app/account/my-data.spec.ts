import { HttpResponse, provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { afterEach, describe, expect, it, vi } from 'vitest';

import { MyData } from './my-data';

describe('my data', () => {
  afterEach(() => vi.restoreAllMocks());
  const render = () => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    const fixture = TestBed.createComponent(MyData);
    fixture.detectChanges();
    const page = fixture.nativeElement as HTMLElement;
    page.querySelector('button')!.click();
    return { fixture, page, asked: TestBed.inject(HttpTestingController).expectOne((r) => r.url === '/api/me/export') };
  };
  const settle = () => new Promise((resolve) => setTimeout(resolve));

  it('is saved under the name the server gives', async () => {
    URL.createObjectURL = vi.fn(() => 'blob:mine');
    let saved = '';
    vi.spyOn(HTMLAnchorElement.prototype, 'click').mockImplementation(function (this: HTMLAnchorElement) { saved = `${this.download} ${this.href}`; });
    const { fixture, page, asked } = render();
    expect(asked.request.headers.get('X-PTA-Request')).toBe('1');
    asked.event(new HttpResponse({ body: new Blob(['zip']), headers: asked.request.headers.set('Content-Disposition', 'attachment; filename="my-data-fabien-gerard-2026-12-31.zip"') }));
    await settle();
    fixture.detectChanges();
    expect(saved).toBe('my-data-fabien-gerard-2026-12-31.zip blob:mine');
    expect(page.querySelector('[role=status]')).not.toBeNull();
  });

  it('is not saved when it cannot be put together', async () => {
    const click = vi.spyOn(HTMLAnchorElement.prototype, 'click');
    const { fixture, page, asked } = render();
    asked.flush(new Blob(['{}']), { status: 502, statusText: 'Bad Gateway' });
    await settle();
    fixture.detectChanges();
    expect(click).not.toHaveBeenCalled();
    expect(page.querySelector('[role=alert]')!.textContent).toContain('try again later');
  });
});
