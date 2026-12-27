import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';

import { CatalogueItem, MySubscriptions } from '../me/my-space.model';
import { ptaRequestHeader } from '../sessions/booking-actions.service';
import { addDays, today } from '../sessions/calendar';
import { price } from '../me/my-space.model';
import { configure, LANGS, setLang } from '../i18n/i18n';
import { NAVIGATE_AWAY } from './payment.service';
import { ShopPage } from './shop-page';

describe('ShopPage', () => {
  let http: HttpTestingController;

  const catalogue: CatalogueItem[] = [
    { id: 'monthly', kind: 'SUBSCRIPTION', name: 'Monthly group pass', price: 139, duration: '1 month', opens: ['Bootcamp', 'Small group hiit'] },
    { id: 'card', kind: 'PASS', name: '10-session group card', price: 220, duration: '1 year', sessions: 10, opens: ['Bootcamp'] },
    { id: 'pt', kind: 'PASS', name: 'Personal training 10x', price: 800, duration: '1 year', sessions: 10, opens: ['Personal training'] },
  ];

  async function render(me: object, mine?: MySubscriptions, online = false, items = catalogue, payments: object[] = []): Promise<ComponentFixture<ShopPage>> {
    const fixture = TestBed.createComponent(ShopPage);
    fixture.detectChanges();
    http.expectOne('/api/catalogue').flush(items);
    http.expectOne('/api/catalogue/payment').flush({ online });
    http.expectOne('/api/me').flush(me);
    await settle(fixture);
    if (mine) {
      http.expectOne('/api/me/subscriptions').flush(mine);
      http.expectOne('/api/me/payments').flush(payments);
      await settle(fixture);
    }
    fixture.detectChanges();
    return fixture;
  }

  const card = (fixture: ComponentFixture<ShopPage>, id: string) =>
    (fixture.nativeElement as HTMLElement).querySelector(`[data-article="${id}"]`) as HTMLElement;


  /** Lets pending promises and effects run, without waiting for open HTTP requests (unlike whenStable). */
  async function settle(f: ComponentFixture<unknown>) {
    await new Promise(resolve => setTimeout(resolve));
    TestBed.tick();
    f.detectChanges();
  }

  let leftFor: string | undefined;

  beforeEach(() => {
    leftFor = undefined;
    TestBed.configureTestingModule({
      providers: [provideRouter([]), provideHttpClient(withInterceptors([ptaRequestHeader])), provideHttpClientTesting(),
        { provide: NAVIGATE_AWAY, useValue: (url: string) => (leftFor = url) }],
    });
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  it('shows the articles in the language chosen, else as written', async () => {
    configure(['fr', 'en'], 'fr');
    setLang('en');
    const fixture = await render({ authenticated: false, linked: false }, undefined, false, [
      { id: 'mois', kind: 'SUBSCRIPTION', name: 'Abonnement mensuel', names: { en: 'Monthly pass' }, description: 'Tous les cours',
        opens: ['Zumba douce', 'Zumba'], openNames: { 'Zumba douce': { en: 'Gentle Zumba' } } }]);
    const words = () => [card(fixture, 'mois').querySelector('h3')!, card(fixture, 'mois').querySelector('.description')!,
      ...card(fixture, 'mois').querySelectorAll('.opens li')].map(e => e.textContent);
    expect(words()).toEqual(['Monthly pass', 'Tous les cours', 'Gentle Zumba', 'Zumba']);
    setLang('fr');
    fixture.detectChanges();
    expect(words()).toEqual(['Abonnement mensuel', 'Tous les cours', 'Zumba douce', 'Zumba']);
    localStorage.removeItem('pta-lang');
    configure(LANGS, 'en');
  });

  it('groups subscriptions and passes, with what each one gives access to', async () => {
    const fixture = await render({ authenticated: false, linked: false });
    const page = fixture.nativeElement as HTMLElement;
    expect([...page.querySelectorAll('.group h2')].map(h => h.textContent)).toEqual(['Subscriptions', 'Passes']);
    const monthly = card(fixture, 'monthly');
    expect(monthly.querySelector('.facts')?.textContent).toContain('1 month');
    expect(monthly.querySelector('.facts')?.textContent).toContain('Unlimited sessions');
    expect([...monthly.querySelectorAll('.opens li')].map(l => l.textContent)).toEqual(['Bootcamp', 'Small group hiit']);
    expect(card(fixture, 'card').querySelector('.facts')?.textContent).toContain('10 sessions');
    expect(monthly.querySelector('a.action')?.textContent?.trim()).toBe('Sign in to request');
  });

  describe('the trial', () => {
    const trial: CatalogueItem = { id: 'trial', kind: 'PASS', name: "Cours d'essai", price: 10, duration: '1 month', sessions: 1,
      opens: ['Zumba'], trial: true };

    it('is offered first to a newcomer', async () => {
      const fixture = await render({ authenticated: false, linked: false }, undefined, false, [trial, ...catalogue]);
      const page = fixture.nativeElement as HTMLElement;
      expect([...page.querySelectorAll('.group h2')].map(h => h.textContent)).toEqual(['Try it first', 'Subscriptions', 'Passes']);
      expect(card(fixture, 'trial').querySelector('.facts')?.textContent).toContain('1 session');
      // a trial is no ordinary pass
      expect([...page.querySelectorAll('#group-PASS ~ .items [data-article]')].map(e => e.getAttribute('data-article'))).not.toContain('trial');
    });

    it('is not offered to who has already been a customer', async () => {
      const fixture = await render({ authenticated: true, name: 'Camille', linked: true, newcomer: false },
        { subscriptions: [], requests: [] }, false, [trial, ...catalogue]);
      expect(card(fixture, 'trial')).toBeNull();
      expect([...(fixture.nativeElement as HTMLElement).querySelectorAll('.group h2')].map(h => h.textContent)).toEqual(['Subscriptions', 'Passes']);
    });
  });

  it('lets a participant request a subscription, which then shows as requested', async () => {
    const fixture = await render({ authenticated: true, name: 'Bob', linked: true }, { subscriptions: [], requests: [] });
    const button = card(fixture, 'monthly').querySelector('button') as HTMLButtonElement;
    expect(button.textContent?.trim()).toBe('Request this subscription');

    button.click();
    const request = http.expectOne('/api/me/subscription-requests');
    expect(request.request.method).toBe('POST');
    expect(request.request.body).toEqual({ articleId: 'monthly' });
    expect(request.request.headers.get('X-PTA-Request')).toBe('1');
    request.flush({ id: 'r1', articleId: 'monthly', name: 'Monthly group pass', requestedAt: '2026-11-23T10:00:00Z', status: 'PENDING' });
    await settle(fixture);

    http.expectOne('/api/me/subscriptions').flush({
      subscriptions: [],
      requests: [{ id: 'r1', articleId: 'monthly', name: 'Monthly group pass', requestedAt: '2026-11-23T10:00:00Z', status: 'PENDING' }],
    });
    await settle(fixture);
    fixture.detectChanges();
    expect(card(fixture, 'monthly').querySelector('.state')?.textContent).toBe('Requested · awaiting confirmation');
    expect(card(fixture, 'monthly').querySelector('button')?.textContent?.trim()).toBe('Cancel request');
  });

  it('shows the subscriptions the participant already holds', async () => {
    const fixture = await render({ authenticated: true, name: 'Alice', linked: true }, {
      subscriptions: [{ id: 's', articleId: 'card', name: '10-session group card', from: '2026-11-01', to: '2027-10-31', sessions: 10, expiresSoon: false, upcoming: false }],
      requests: [],
    });
    expect(card(fixture, 'card').querySelector('.state.is-owned')?.textContent).toMatch(/^You have it until .*2027/);
    expect(card(fixture, 'card').querySelector('button')).toBeNull();
  });

  it('explains a refused request', async () => {
    const fixture = await render({ authenticated: true, name: 'Bob', linked: true }, { subscriptions: [], requests: [] });
    (card(fixture, 'pt').querySelector('button') as HTMLButtonElement).click();
    http.expectOne('/api/me/subscription-requests').flush(
      { status: 409, detail: 'You have already requested this subscription.' }, { status: 409, statusText: 'Conflict' });
    await settle(fixture);
    fixture.detectChanges();
    expect(card(fixture, 'pt').querySelector('[role="alert"]')?.textContent).toBe('You have already requested this subscription.');
  });

  describe('online payment', () => {
    const bob = { authenticated: true, name: 'Bob', linked: true };
    const none: MySubscriptions = { subscriptions: [], requests: [] };

    function buyButton(fixture: ComponentFixture<ShopPage>, id: string) {
      return [...card(fixture, id).querySelectorAll('button')].find(b => b.textContent?.includes('Buy online')) as HTMLButtonElement;
    }

    it('offers to buy online, the desk request staying possible', async () => {
      const fixture = await render(bob, none, true);
      const monthly = card(fixture, 'monthly');
      expect(buyButton(fixture, 'monthly').textContent?.trim()).toBe(`Buy online · ${price(139)}`);
      expect([...monthly.querySelectorAll('button')].map(b => b.textContent?.trim())).toContain('Request it instead');
      expect((fixture.nativeElement as HTMLElement).querySelector('.lead')?.textContent).toContain('Buy it online');
    });

    it('asks for the start date, then sends the participant to the payment page', async () => {
      const fixture = await render(bob, none, true);
      buyButton(fixture, 'monthly').click();
      fixture.detectChanges();

      const form = card(fixture, 'monthly').querySelector('form.buy') as HTMLFormElement;
      const date = form.querySelector('input[type="date"]') as HTMLInputElement;
      expect(date.value).toBe(today());
      expect(date.min).toBe(today());
      expect(date.max).toBe(addDays(today(), 60));
      expect(form.textContent).toContain("Stripe's secure page");

      date.value = addDays(today(), 3);
      date.dispatchEvent(new Event('input'));
      fixture.detectChanges();
      (form.querySelector('button[type="submit"]') as HTMLButtonElement).click();

      const request = http.expectOne('/api/me/payments');
      expect(request.request.method).toBe('POST');
      expect(request.request.body).toEqual({ articleId: 'monthly', startDate: addDays(today(), 3), language: 'en' });
      expect(request.request.headers.get('X-PTA-Request')).toBe('1');
      request.flush({ id: 'o1', checkoutUrl: 'https://checkout.stripe.test/c/pay/cs_1' });
      await settle(fixture);
      expect(leftFor).toBe('https://checkout.stripe.test/c/pay/cs_1');
    });

    it('refuses a start date out of range before calling the server', async () => {
      const fixture = await render(bob, none, true);
      buyButton(fixture, 'monthly').click();
      fixture.detectChanges();
      const form = card(fixture, 'monthly').querySelector('form.buy') as HTMLFormElement;
      const date = form.querySelector('input[type="date"]') as HTMLInputElement;
      date.value = addDays(today(), 61);
      date.dispatchEvent(new Event('input'));
      fixture.detectChanges();

      expect(date.getAttribute('aria-invalid')).toBe('true');
      expect(form.querySelector('.invalid')?.textContent).toContain('Choose a day between today and');
      expect((form.querySelector('button[type="submit"]') as HTMLButtonElement).disabled).toBe(true);
    });

    it('explains a refused payment and lets the participant go back', async () => {
      const fixture = await render(bob, none, true);
      buyButton(fixture, 'monthly').click();
      fixture.detectChanges();
      (card(fixture, 'monthly').querySelector('button[type="submit"]') as HTMLButtonElement).click();
      http.expectOne('/api/me/payments').flush(
        { status: 409, detail: 'You already hold Monthly group pass until 23 Dec 2026: choose a start after that day.' },
        { status: 409, statusText: 'Conflict' });
      await settle(fixture);

      expect(card(fixture, 'monthly').querySelector('[role="alert"]')?.textContent).toContain('You already hold Monthly group pass');
      expect(leftFor).toBeUndefined();
      [...card(fixture, 'monthly').querySelectorAll('button')].find(b => b.textContent?.trim() === 'Back')!.click();
      fixture.detectChanges();
      expect(card(fixture, 'monthly').querySelector('form.buy')).toBeNull();
    });

    it('sells a programme online only, with no start to choose', async () => {
      const program: CatalogueItem = { id: 'dance', kind: 'PROGRAM', name: 'Programme Dance fit', price: 39, opens: [] };
      const fixture = await render(bob, none, true, [...catalogue, program]);
      const page = fixture.nativeElement as HTMLElement;
      expect(page.querySelector('#group-PROGRAM')?.textContent).toBe('Programmes');
      const dance = card(fixture, 'dance');
      expect(dance.querySelector('.facts')?.textContent).toContain('My programme');
      expect([...dance.querySelectorAll('button')].map(b => b.textContent?.trim())).toEqual([`Buy online · ${price(39)}`]);

      buyButton(fixture, 'dance').click();
      const request = http.expectOne('/api/me/payments');
      expect(request.request.body).toEqual({ articleId: 'dance', startDate: today(), language: 'en' });
      request.flush({ id: 'o2', checkoutUrl: 'https://checkout.stripe.test/c/pay/cs_2' });
      await settle(fixture);
      expect(leftFor).toBe('https://checkout.stripe.test/c/pay/cs_2');
    });

    it('sells what is opened online once, then opens it', async () => {
      const items: CatalogueItem[] = [
        { id: 'warm-up', kind: 'DIGITAL', name: 'Warm-up', price: 12, opens: [], holds: ['The video', 'The plan'] },
        { id: 'plan', kind: 'DIGITAL', name: 'Plan', price: 9, opens: [], holds: ['The plan'] },
        { id: 'home', kind: 'EXERCISES', name: 'At home', price: 15, opens: [] }];
      const fixture = await render({ authenticated: true, linked: true }, { subscriptions: [], requests: [] }, true, items, [
        { articleId: 'warm-up', digital: true, status: 'ACTIVATED' }, { articleId: 'plan', digital: true, status: 'REFUNDED' }]);
      expect([...card(fixture, 'warm-up').querySelectorAll('.opens li')].map(li => li.textContent)).toEqual(['The video', 'The plan']);
      expect(card(fixture, 'warm-up').querySelector('footer button')).toBeNull();
      expect(card(fixture, 'warm-up').querySelector('footer a')?.getAttribute('href')).toBe('/me/library');
      for (const id of ['plan', 'home']) expect(card(fixture, id).querySelectorAll('footer button')).toHaveLength(1);
      card(fixture, 'home').querySelector<HTMLButtonElement>('footer button')!.click();
      const request = http.expectOne('/api/me/payments');
      expect(request.request.body).toMatchObject({ articleId: 'home' });
      request.flush({ id: 'o4', checkoutUrl: 'https://checkout.stripe.test/c/pay/cs_4' });
      await settle(fixture);
      expect(leftFor).toContain('cs_4');
    });

    it('sells a product online, unless sold out', async () => {
      const bottle: CatalogueItem = { id: 'bottle', kind: 'PRODUCT', name: 'Steel bottle', price: 24, opens: [], soldOut: false };
      const shirt: CatalogueItem = { id: 'shirt', kind: 'PRODUCT', name: 'T-shirt', price: 35, opens: [], soldOut: true };
      const fixture = await render(bob, none, true, [...catalogue, bottle, shirt]);
      expect((fixture.nativeElement as HTMLElement).querySelector('#group-PRODUCT')?.textContent).toBe('Products');
      expect(card(fixture, 'bottle').querySelector('.facts')?.textContent?.trim()).toBe('Collected at the studio');
      expect(card(fixture, 'shirt').querySelectorAll('button').length).toBe(0);
      expect(card(fixture, 'shirt').querySelector('.state')?.textContent).toBe('Sold out');

      buyButton(fixture, 'bottle').click();
      const request = http.expectOne('/api/me/payments');
      expect(request.request.body).toEqual({ articleId: 'bottle', startDate: today(), language: 'en' });
      request.flush({ id: 'o3', checkoutUrl: 'https://checkout.stripe.test/c/pay/cs_3' });
      await settle(fixture);
      expect(leftFor).toBe('https://checkout.stripe.test/c/pay/cs_3');
    });

    it('does not let a programme be requested at the desk', async () => {
      const program: CatalogueItem = { id: 'dance', kind: 'PROGRAM', name: 'Programme Dance fit', price: 39, opens: [] };
      const fixture = await render(bob, none, false, [...catalogue, program]);
      const dance = card(fixture, 'dance');
      expect(dance.querySelectorAll('button').length).toBe(0);
      expect(dance.querySelector('.state')?.textContent).toBe('Bought online only.');
    });

    it('lets a pending desk request be paid online', async () => {
      const fixture = await render(bob, {
        subscriptions: [],
        requests: [{ id: 'r1', articleId: 'card', name: '10-session group card', requestedAt: '2026-11-23T10:00:00Z', status: 'PENDING' }],
      }, true);
      const labels = [...card(fixture, 'card').querySelectorAll('button')].map(b => b.textContent?.trim());
      expect(labels).toEqual(['Pay online now', 'Cancel request', 'Offer it']);
    });

    it('lets a participant offer a subscription or a pass, held or not, and pay it', async () => {
      const trial = { ...catalogue[1], id: 'trial', trial: true };
      const unpriced = { ...catalogue[1], id: 'unpriced', price: undefined };
      const offer = (f: ComponentFixture<ShopPage>, id: string) => [...card(f, id).querySelectorAll('button')].find(b => b.textContent?.trim() === 'Offer it');
      const holds = { subscriptions: [{ id: 's', articleId: 'monthly', name: 'Monthly group pass', from: today(), to: addDays(today(), 20), sessions: 1 }], requests: [] } as unknown as MySubscriptions;
      const fixture = await render(bob, holds, true, [...catalogue, trial, unpriced] as CatalogueItem[]);
      expect(['monthly', 'card', 'trial', 'unpriced'].map(id => !!offer(fixture, id))).toEqual([true, true, false, false]);
      offer(fixture, 'monthly')!.click();
      // its form is loaded apart
      for (let i = 0; i < 200 && !card(fixture, 'monthly').querySelector('pta-offer-form'); i++) await settle(fixture);
      const form = card(fixture, 'monthly').querySelector('pta-offer-form form')!;
      http.expectOne('/api/me/reward-offers').flush({ monthly: 2 });
      await settle(fixture);
      expect(form.textContent).toContain('If a new client uses it, you get 2 months free.');
      const type = (name: string, value: string) => {
        const field = form.querySelector<HTMLInputElement>(`[name=${name}]`)!;
        field.value = value;
        field.dispatchEvent(new Event('input'));
      };
      type('address', ' friend@example.test ');
      type('message', 'Bravo');
      const send = async (answer: object, status = 201) => {
        form.dispatchEvent(new Event('submit'));
        const call = http.expectOne(r => r.method === 'POST' && r.url === '/api/me/gifts');
        call.flush(answer, { status, statusText: 'x' });
        await settle(fixture);
        return call.request.body;
      };
      expect(await send({ detail: 'x', code: 'GiftMessageInvalid' }, 400)).toEqual({ article: 'monthly', address: 'friend@example.test', language: 'en', message: 'Bravo' });
      expect(form.querySelector('[role=alert]')?.textContent).toContain('no links');
      await send({ id: 'g1' });
      expect(form.querySelector('[role=alert]')?.textContent).toContain('nothing was charged');
      expect(form.querySelector<HTMLInputElement>('[name=address]')!.value).toBe('');
      expect(leftFor).toBeUndefined();
      type('address', 'friend@example.test');
      await send({ id: 'g2', checkoutUrl: 'https://checkout.stripe.test/1' });
      expect(leftFor).toBe('https://checkout.stripe.test/1');
    });

    it('offers nothing where nothing can be paid online', async () => {
      const fixture = await render(bob, { subscriptions: [], requests: [] }, false);
      expect((fixture.nativeElement as HTMLElement).textContent).not.toContain('Offer it');
    });

    it('tells a participant back from a cancelled payment that nothing was charged', async () => {
      const fixture = TestBed.createComponent(ShopPage);
      fixture.componentRef.setInput('payment', 'cancelled');
      fixture.detectChanges();
      http.expectOne('/api/catalogue').flush(catalogue);
      http.expectOne('/api/catalogue/payment').flush({ online: true });
      http.expectOne('/api/me').flush({ authenticated: false, linked: false });
      await settle(fixture);
      const page = fixture.nativeElement as HTMLElement;
      expect(page.querySelector('[role="status"]')?.textContent).toContain('Payment cancelled. Nothing was charged.');
      (page.querySelector('[role="status"] button') as HTMLButtonElement).click();
      fixture.detectChanges();
      expect(page.querySelector('[role="status"]')).toBeNull();
    });
  });
});
