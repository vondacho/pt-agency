import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';

import { setLang } from '../i18n/i18n';
import { addDays, startOfWeek, today } from '@pta/webui-kit/dates';
import { SessionOverviewDialog } from './session-overview';
import { SessionOverview } from './session-overview.model';
import { Me, Session } from './session.model';

describe('SessionOverviewDialog', () => {
  let http: HttpTestingController;
  const day = addDays(startOfWeek(today()), 9);
  const alice: Me = { authenticated: true, name: 'Alice', linked: true };

  const session: Session = {
    id: 'bootcamp', title: 'Bootcamp', day, start: '10:00:00', stop: '11:00:00', location: 'Parc de Milan',
    minSeats: 3, maxSeats: 20, bookedSeats: 2, availableSeats: 18, waitlisted: 0, confirmed: false,
    instructor: 'Marco Rossi',
  };

  const overview = (overrides: Partial<SessionOverview> = {}): SessionOverview => ({
    session,
    course: { objectives: ['Outdoor circuits', 'Team spirit'], level: 'All levels', prerequisites: 'From 14 years.', whatToBring: 'Water and a mat.' },
    instructor: { id: 'i', name: 'Marco Rossi', bio: 'Group coach.' },
    venue: { id: 'v', name: 'Parc de Milan', address: 'Avenue de Milan, 1007 Lausanne', accessNotes: 'At the fountain.', mapUrl: 'https://map.example/milan' },
    note: 'Partner challenge',
    cancellationHours: 12,
    cancellableUntil: `${addDays(day, -1)}T22:00:00`,
    cancellationOpen: true,
    access: [
      { id: 'u', name: 'Unlimited pass', onSale: true, held: false },
      { id: 'g', name: '10-session group card', onSale: true, held: false },
    ],
    youHoldOne: false,
    incomplete: false,
    ...overrides,
  });

  async function render(answer: SessionOverview | 'error', me: Me = alice) {
    const fixture: ComponentFixture<SessionOverviewDialog> = TestBed.createComponent(SessionOverviewDialog);
    fixture.componentRef.setInput('sessionId', 'bootcamp');
    fixture.componentRef.setInput('me', me);
    fixture.componentRef.setInput('today', today());
    fixture.componentRef.setInput('now', 0);
    fixture.detectChanges();
    const request = http.expectOne('/api/sessions/bootcamp/overview');
    if (answer === 'error') request.flush({ detail: 'down' }, { status: 502, statusText: 'Bad Gateway' });
    else request.flush(answer);
    await fixture.whenStable();
    fixture.detectChanges();
    return { fixture, dialog: fixture.nativeElement.querySelector('dialog') as HTMLDialogElement };
  }

  /** Selects the tab and returns its panel's text. */
  function panel(fixture: ComponentFixture<SessionOverviewDialog>, label: string): string {
    const dialog = fixture.nativeElement.querySelector('dialog') as HTMLDialogElement;
    const tab = [...dialog.querySelectorAll<HTMLButtonElement>('[role="tab"]')].find(t => t.textContent?.trim() === label)!;
    tab.click();
    fixture.detectChanges();
    return dialog.querySelector('[role="tabpanel"]')?.textContent ?? '';
  }

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()] });
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  it('opens as a dialog named after the session', async () => {
    const { dialog } = await render(overview());
    expect(dialog.open).toBe(true);
    expect(dialog.getAttribute('aria-labelledby')).toBe('overview-title');
    expect(dialog.querySelector('#overview-title')?.textContent).toBe('Bootcamp');
    expect(dialog.querySelector('.facts')?.textContent).toContain('10:00–11:00');
  });

  it('sums up the key facts above the tabs', async () => {
    const { dialog } = await render(overview());
    const facts = dialog.querySelector('.facts')?.textContent ?? '';
    expect(dialog.querySelector('.top .badge')?.textContent).toBe('Needs 1 more to take place');
    expect(facts).toContain('Parc de Milan');
    expect(facts).toContain('with Marco Rossi');
    expect([...dialog.querySelectorAll('[role="tab"]')].map(t => t.textContent?.trim())).toEqual(['About', 'Where & who', 'How to join']);
  });

  it('opens on what the course is about', async () => {
    const { dialog } = await render(overview());
    expect(dialog.querySelector('[role="tab"][aria-selected="true"]')?.textContent?.trim()).toBe('About');
    expect([...dialog.querySelectorAll('.objectives li')].map(li => li.textContent)).toEqual(['Outdoor circuits', 'Team spirit']);
    expect(dialog.querySelector('.chip')?.textContent).toBe('All levels');
    expect(dialog.querySelector('.note')?.textContent).toBe('Partner challenge');
    // the other tabs' content is not on the page meanwhile
    expect(dialog.textContent).not.toContain('Avenue de Milan');
  });

  it('tells about the course in the language chosen, else as written', async () => {
    setLang('fr');
    const { fixture, dialog } = await render(overview({ course: { objectives: ['Outdoor circuits', 'Team spirit'], whatToBring: 'Water and a mat.', level: 'All levels', prerequisites: 'From 14 years.',
      translations: { fr: { objectives: ['Esprit d’équipe'], level: 'Tous niveaux', prerequisites: 'Dès 14 ans.' }, de: { whatToBring: 'Wasser' } } } }));
    const objectives = () => [...dialog.querySelectorAll('.objectives li')].map(li => li.textContent);
    expect(objectives()).toEqual(['Esprit d’équipe']);
    expect(dialog.querySelector('.chip')?.textContent).toBe('Tous niveaux');
    dialog.querySelectorAll<HTMLButtonElement>('[role="tab"]')[2].click();
    fixture.detectChanges();
    expect(dialog.textContent).toContain('Water and a mat.');
    expect(dialog.textContent).toContain('Dès 14 ans.');
    setLang('de');
    fixture.detectChanges();
    expect(dialog.textContent).toContain('From 14 years.');
    expect(dialog.textContent).toContain('Wasser');
    setLang('en');
    localStorage.removeItem('pta-lang');
  });

  it('tells where and with whom', async () => {
    const { fixture, dialog } = await render(overview());
    const text = panel(fixture, 'Where & who');
    expect(text).toContain('Avenue de Milan, 1007 Lausanne');
    expect(text).toContain('At the fountain.');
    expect(text).toContain('Marco Rossi');
    expect(text).toContain('Group coach.');
    const map = dialog.querySelector<HTMLAnchorElement>('a[href="https://map.example/milan"]')!;
    expect(map.target).toBe('_blank');
    expect(map.rel).toContain('noopener');
  });

  it('shows the map only when asked, in place of a link to one', async () => {
    const placed = { id: 'v', name: 'Parc de Milan', position: { latitude: 46.5147, longitude: 6.6219 }, country: 'LI' };
    const { fixture, dialog } = await render(overview({ venue: placed }));
    const show = async () => { for (let i = 0; i < 8; i++) { await new Promise(r => setTimeout(r)); fixture.detectChanges(); } };
    http.expectNone('/api/map');
    panel(fixture, 'Where & who');
    expect(dialog.querySelector('.card a')).toBeNull();
    await show();
    http.expectOne('/api/map').flush({ tiles: 'https://tiles.test/{z}/{x}/{y}.png', countries: ['CH', 'LI'] });
    await show();
    const toggle = dialog.querySelector<HTMLButtonElement>('pta-map-toggle button')!;
    expect([toggle.textContent, dialog.querySelector('pta-venue-map')]).toEqual(['Show the map', null]);
    toggle.click();
    // its code is fetched then
    await vi.waitFor(async () => { await show(); expect(dialog.querySelector('pta-venue-map')).not.toBeNull(); }, 4000);
    expect(toggle.getAttribute('aria-expanded')).toBe('true');
  });

  it('has no map in a country it does not cover', async () => {
    const { fixture, dialog } = await render(overview({ venue: { id: 'v', name: 'Lisboa', position: { latitude: 38.72, longitude: -9.14 }, country: 'PT' } }));
    panel(fixture, 'Where & who');
    TestBed.tick();
    http.expectOne('/api/map').flush({ tiles: 'https://tiles.test/{z}/{x}/{y}.png', countries: ['CH', 'LI'] });
    await new Promise(r => setTimeout(r));
    fixture.detectChanges();
    expect(dialog.querySelector('pta-map-toggle button')).toBeNull();
    expect(dialog.querySelector('.card a')).toBeNull();
  });

  const withTrial = () => overview({ access: [
    { id: 't', name: "Cours d'essai", onSale: true, held: false, trial: true, price: 10 },
    { id: 'u', name: 'Unlimited pass', onSale: true, held: false },
  ] });

  it('offers a newcomer to try first', async () => {
    const { fixture, dialog } = await render(withTrial(), { ...alice, newcomer: true });
    expect(panel(fixture, 'How to join')).toContain("New here? Try it with Cours d'essai, for");
    expect(dialog.querySelector('.try')?.textContent).toContain('10');
  });

  it('does not offer the trial to who has already been a customer', async () => {
    const { fixture, dialog } = await render(withTrial(), { ...alice, newcomer: false });
    const text = panel(fixture, 'How to join');
    expect(dialog.querySelector('.try')).toBeNull();
    expect(text).toContain('Included in Unlimited pass.');
  });

  it('tells how to join', async () => {
    const { fixture, dialog } = await render(overview());
    const text = panel(fixture, 'How to join');
    expect(text).toContain('Included in Unlimited pass, 10-session group card.');
    expect(text).toContain("You don't hold one yet.");
    expect(dialog.querySelector('a[href="/shop"]')?.textContent).toContain('See the shop');
    expect(text).toContain('20 seats, 2 taken.');
    expect(text).toContain('at least 3 participants');
    expect(text).toContain('waiting list');
    expect(text).toMatch(/Free cancellation until .*12 h before the start/);
    expect(text).toContain('From 14 years.');
    expect(text).toContain('Water and a mat.');
  });

  it('tells a participant which subscription they hold', async () => {
    const { fixture, dialog } = await render(overview({
      youHoldOne: true,
      access: [{ id: 's', name: 'Summer pass', onSale: false, held: true }],
    }));
    expect(panel(fixture, 'How to join')).toContain('You have one: Summer pass.');
    expect(dialog.querySelector('a[href="/shop"]')).toBeNull();
  });

  it('tells a participant they have a free session', async () => {
    const { fixture } = await render(overview({
      youHoldOne: true,
      access: [{ id: 'hiit', name: 'Bootcamp', onSale: false, held: true, offered: true }],
    }));
    expect(panel(fixture, 'How to join')).toContain('Free session: Bootcamp');
  });

  it('tells a participant their free session is reserved elsewhere', async () => {
    const { fixture } = await render(overview({
      youHoldOne: false,
      access: [{ id: 'hiit', name: 'Bootcamp', onSale: false, held: false, offered: true, reserved: true }],
    }));
    const text = panel(fixture, 'How to join');
    expect(text).toContain('Your free session is reserved by another booking');
    expect(text).not.toContain("You don't hold one yet");
  });

  it('moves between tabs with the keyboard, only the selected tab being focusable', async () => {
    const { fixture, dialog } = await render(overview());
    const tabs = () => [...dialog.querySelectorAll<HTMLButtonElement>('[role="tab"]')];
    expect(tabs().map(t => t.tabIndex)).toEqual([0, -1, -1]);
    const panelEl = dialog.querySelector('[role="tabpanel"]')!;
    expect(panelEl.getAttribute('aria-labelledby')).toBe(tabs()[0].id);

    const key = (k: string) => {
      dialog.querySelector('[role="tablist"]')!.dispatchEvent(new KeyboardEvent('keydown', { key: k, bubbles: true }));
      fixture.detectChanges();
    };
    key('ArrowRight');
    expect(tabs()[1].getAttribute('aria-selected')).toBe('true');
    expect(tabs().map(t => t.tabIndex)).toEqual([-1, 0, -1]);
    key('End');
    expect(tabs()[2].getAttribute('aria-selected')).toBe('true');
    key('ArrowRight');
    expect(tabs()[0].getAttribute('aria-selected')).toBe('true');
    key('ArrowLeft');
    expect(tabs()[2].getAttribute('aria-selected')).toBe('true');
    key('Home');
    expect(tabs()[0].getAttribute('aria-selected')).toBe('true');
  });

  it('offers the booking actions, and closes the cancellation of a booked seat past the deadline', async () => {
    const { dialog } = await render(overview());
    expect(dialog.querySelector('pta-session-actions button')?.textContent).toContain('Book');

    http.verify();
    const closed = await render(overview({ session: { ...session, participantBooking: 'DONE' }, cancellationOpen: false }));
    expect(closed.dialog.querySelector('pta-session-actions button')).toBeNull();
    expect(closed.dialog.querySelector('pta-session-actions .hint')?.textContent).toContain('Cancellation closed');
    expect(panel(closed.fixture, 'How to join')).toContain('Cancellations closed');
  });

  it('invites to sign in when nobody is signed in', async () => {
    const { fixture, dialog } = await render(overview({ youHoldOne: undefined }), { authenticated: false, linked: false });
    expect(dialog.querySelector('pta-session-actions a[href^="/login?pta_mode="]')?.textContent).toContain('Sign in to book');
    expect(panel(fixture, 'How to join')).not.toContain("You don't hold one");
  });

  it('says when details are missing, and offers to retry on error', async () => {
    const { dialog } = await render(overview({ course: undefined, access: [], youHoldOne: undefined, incomplete: true }));
    expect(dialog.querySelector('.incomplete')?.textContent).toContain('temporarily unavailable');
    expect(dialog.querySelector('.objectives')).toBeNull();

    const failed = await render('error');
    expect(failed.dialog.querySelector('[role="alert"]')?.textContent).toContain('could not be loaded');
    failed.dialog.querySelector<HTMLButtonElement>('[role="alert"] button')!.click();
    TestBed.tick();
    http.expectOne('/api/sessions/bootcamp/overview').flush(overview());
  });

  it('asks to close on Esc, on the close button and on the backdrop', async () => {
    const { fixture, dialog } = await render(overview());
    let closes = 0;
    fixture.componentInstance.closed.subscribe(() => closes++);

    const esc = new Event('cancel', { cancelable: true });
    dialog.dispatchEvent(esc);
    expect(esc.defaultPrevented).toBe(true);
    dialog.querySelector<HTMLButtonElement>('.close')!.click();
    dialog.dispatchEvent(new MouseEvent('click', { bubbles: true }));
    dialog.querySelector<HTMLElement>('.body')!.click();
    expect(closes).toBe(3);
  });

  it('gives the focus back to what opened it', async () => {
    const opener = document.createElement('button');
    document.body.appendChild(opener);
    opener.focus();
    try {
      const { fixture } = await render(overview());
      fixture.destroy();
      expect(document.activeElement).toBe(opener);
    } finally {
      opener.remove();
    }
  });
});
