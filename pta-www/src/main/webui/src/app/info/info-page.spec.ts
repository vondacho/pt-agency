import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';

import { InfoPage, InfoTopic } from './info-page';

describe('InfoPage', () => {
  beforeEach(() => TestBed.configureTestingModule({ providers: [provideRouter([])] }));

  it.each<[InfoTopic, string]>([
    ['contact', 'Contact'],
    ['terms', 'Terms of use'],
    ['privacy', 'Privacy policy'],
  ])('tells the %s', (topic, title) => {
    const fixture = TestBed.createComponent(InfoPage);
    fixture.componentRef.setInput('topic', topic);
    fixture.detectChanges();
    expect((fixture.nativeElement as HTMLElement).querySelector('h1')?.textContent).toBe(title);
  });
});
