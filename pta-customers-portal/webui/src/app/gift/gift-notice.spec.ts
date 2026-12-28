import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';

import { GiftNotice } from './gift-notice';

describe('GiftNotice', () => {
  function render(kept?: object) {
    if (kept) localStorage.setItem('pta-gift', JSON.stringify(kept));
    TestBed.configureTestingModule({ providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()] });
    const fixture = TestBed.createComponent(GiftNotice);
    fixture.detectChanges();
    return { fixture, page: fixture.nativeElement as HTMLElement };
  }
  beforeEach(() => localStorage.removeItem('pta-gift'));
  afterEach(() => localStorage.removeItem('pta-gift'));

  it('is not there without a gift', () => expect(render().page.textContent?.trim()).toBe(''));

  it('leads to the gift whose link they opened before signing in, until they close it', () => {
    const { fixture, page } = render({ token: 'abc' });
    expect(page.querySelector('[role=status]')?.textContent).toContain('A gift is waiting for you.');
    expect(page.querySelector('a')?.getAttribute('href')).toBe('/gift');
    page.querySelector('button')!.click();
    fixture.detectChanges();
    expect(page.textContent?.trim()).toBe('');
    expect(localStorage.getItem('pta-gift')).toBeNull();
  });

  it('says what became of it', () => {
    const { page } = render({ outcome: 'GIVEN' });
    expect(page.textContent).toContain('Your gift is in your space.');
    expect(page.textContent).not.toContain('waiting');
  });
});
