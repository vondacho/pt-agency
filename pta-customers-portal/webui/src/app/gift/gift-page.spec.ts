import { Component } from '@angular/core';
import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';

import { lang, setLang } from '../i18n/i18n';
import { ptaRequestHeader } from '../sessions/booking-actions.service';
import { Me } from '../sessions/session.model';
import { GiftNotice } from './gift-notice';
import { GiftPage } from './gift-page';
import { terms } from './gift.service';

const settle = async () => { for (let i = 0; i < 5; i++) await new Promise(r => setTimeout(r)); };
const kept = () => localStorage.getItem('pta-gift');

@Component({ template: 'home' })
class Home {}

describe('Gift', () => {
  let http: HttpTestingController;

  beforeEach(() => {
    localStorage.removeItem('pta-gift');
    TestBed.configureTestingModule({
      providers: [provideRouter([{ path: 'gift', component: GiftPage }, { path: '', component: Home }]), provideHttpClient(withInterceptors([ptaRequestHeader])), provideHttpClientTesting()],
    });
    http = TestBed.inject(HttpTestingController);
  });
  afterEach(() => {
    setLang('en');
    localStorage.removeItem('pta-lang');
    localStorage.removeItem('pta-gift');
  });

  async function open(url: string, me: Me, offer?: object) {
    const harness = await RouterTestingHarness.create(url);
    http.expectOne('/api/me').flush(me);
    if (offer) {
      const call = http.expectOne('/api/gifts/lookup');
      expect(call.request.body).toEqual({ token: 'the-token' });
      call.flush(offer);
    }
    const step = async () => { await settle(); harness.detectChanges(); await settle(); };
    await step();
    return { step, page: harness.routeNativeElement! };
  }
  const visitor: Me = { authenticated: false, linked: false, newcomer: true };
  const alice: Me = { authenticated: true, linked: true, name: 'Alice', newcomer: false };
  const sent = { state: 'SENT', giver: 'Lia', message: 'Well done!\n<b>Enjoy</b>', expiresAt: '2027-12-01T10:00:00Z', item: { name: 'Card 10', names: { de: 'Zehnerkarte' }, duration: 'P3M', sessions: 10 } };

  it('shows who offers what, their words as written, and the way to sign in', async () => {
    const { page } = await open('/gift#the-token', visitor, sent);
    expect(page.querySelector('h1')?.textContent).toBe('Lia has a gift for you');
    expect(page.querySelector('.item')?.textContent).toBe('Card 103 months · 10 sessions');
    expect(page.querySelector('.message')?.textContent).toBe('Well done!\n<b>Enjoy</b>');
    expect(page.querySelector('.action')?.getAttribute('href')).toMatch(/^\/login\?/);
    expect(kept()).toBe('{"token":"the-token"}');
    expect(TestBed.inject(Router).url).toBe('/gift');
  });

  it('speaks the e-mail’s language', async () => {
    const { page } = await open('/gift#the-token', visitor, { ...sent, language: 'de' });
    expect(lang()).toBe('de');
    expect(page.querySelector('.item')?.textContent).toBe('Zehnerkarte3 Monate · 10 Trainings');
  });

  it('is a participant’s at once, then their space says so', async () => {
    const { step, page } = await open('/gift#the-token', alice, sent);
    page.querySelector<HTMLButtonElement>('button.action')!.click();
    const call = http.expectOne('/api/me/gift');
    expect(call.request.body).toEqual({ token: 'the-token' });
    call.flush({ gift: 'GIVEN' });
    await step();
    expect(TestBed.inject(Router).url).toBe('/');
    expect(kept()).toBe('{"outcome":"GIVEN"}');
  });

  it('tells a participant what went wrong, to try again', async () => {
    const { step, page } = await open('/gift#the-token', alice, sent);
    page.querySelector<HTMLButtonElement>('button.action')!.click();
    http.expectOne('/api/me/gift').flush({ gift: 'FAILED' });
    await step();
    expect(page.querySelector('[role=alert]')?.textContent).toContain('could not be added yet');
    page.querySelector<HTMLButtonElement>('button.action')!.click();
    http.expectOne('/api/me/gift').flush({ gift: 'REFUSED' });
    await step();
    expect(page.querySelector('[role=alert]')?.textContent).toContain('used, cancelled or replaced');
  });

  it('has who signed in without a profile complete it', async () => {
    const { page } = await open('/gift#the-token', { authenticated: true, linked: false, newcomer: true }, sent);
    expect(page.querySelector('.action')?.getAttribute('href')).toBe('/me/complete');
  });

  it('says when the link no longer works', async () => {
    const { page } = await open('/gift#the-token', visitor, { state: 'USED' });
    expect(page.textContent).toContain('it works only once');
    expect(kept()).toBeNull();
  });

  it('says so without a link', async () => {
    expect((await open('/gift', visitor)).page.textContent).toContain('no longer open');
  });

  it('asks again from their space for what could not be given', async () => {
    localStorage.setItem('pta-gift', '{"token":"the-token","outcome":"FAILED"}');
    const fixture = TestBed.createComponent(GiftNotice);
    fixture.detectChanges();
    const page = fixture.nativeElement as HTMLElement;
    page.querySelector('button')!.click();
    http.expectOne('/api/me/gift').flush({ gift: 'GIVEN' });
    await settle();
    fixture.detectChanges();
    expect(page.textContent).toContain('Your gift is in your space.');
    page.querySelector('button')!.click();
    expect(kept()).toBeNull();
  });

  it('tells how long it lasts', () => {
    expect(terms({ name: 'x', duration: 'P1Y', sessions: null })).toBe('1 year · Unlimited sessions');
    expect(terms({ name: 'x', duration: 'P14D', sessions: 1 })).toBe('2 weeks · 1 session');
    expect(terms({ name: 'x', duration: 'P1D', sessions: 1 })).toBe('1 day · 1 session');
  });
});
