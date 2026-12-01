import { TestBed } from '@angular/core/testing';

import { ThemeService } from './theme.service';

describe('ThemeService', () => {
  beforeEach(() => {
    localStorage.removeItem('pta-theme');
    delete document.documentElement.dataset['theme'];
  });

  it('follows the system until the participant chooses', () => {
    const service = TestBed.inject(ThemeService);
    expect(service.chosen()).toBeNull();
    expect(document.documentElement.dataset['theme']).toBeUndefined();
  });

  it('switches to the other mode and keeps it', () => {
    const service = TestBed.inject(ThemeService);
    const first = service.theme();

    service.toggle();

    const other = first === 'dark' ? 'light' : 'dark';
    expect(service.theme()).toBe(other);
    expect(document.documentElement.dataset['theme']).toBe(other);
    expect(localStorage.getItem('pta-theme')).toBe(other);
  });

  it('restores the kept mode', () => {
    localStorage.setItem('pta-theme', 'dark');
    const service = TestBed.inject(ThemeService);
    expect(service.theme()).toBe('dark');
    expect(document.documentElement.dataset['theme']).toBe('dark');
  });

  it('follows the system again once the choice is cleared', () => {
    const service = TestBed.inject(ThemeService);
    service.choose('light');
    service.choose(null);
    expect(localStorage.getItem('pta-theme')).toBeNull();
    expect(document.documentElement.dataset['theme']).toBeUndefined();
  });

  it('tells the sign-in pages the mode in effect', () => {
    const service = TestBed.inject(ThemeService);
    service.choose('dark');
    expect(service.signInUrl()).toBe('/login?pta_mode=dark&ui_locales=en');
    service.choose('light');
    expect(service.signInUrl()).toBe('/login?pta_mode=light&ui_locales=en');
  });
});
