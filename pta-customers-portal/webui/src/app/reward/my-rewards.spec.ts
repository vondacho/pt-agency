import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';

import { ptaRequestHeader } from '../sessions/booking-actions.service';
import { MyRewards } from './my-rewards';

const settle = async () => { for (let i = 0; i < 5; i++) await new Promise(r => setTimeout(r)); };

describe('MyRewards', () => {
  let http: HttpTestingController;
  const given = { id: 'r1', kind: 'MONTHS', amount: 1, state: 'GIVEN', name: 'Yearly', from: '2026-12-01', to: '2026-12-31', sessions: [] };
  const open = { id: 'r2', kind: 'SESSION', amount: 1, state: 'TO_CHOOSE', chooseBefore: '2027-12-01T10:00:00Z', sessions: [{ id: 'zumba', name: 'Zumba' }, { id: 'yoga', name: 'Yoga' }] };

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(withInterceptors([ptaRequestHeader])), provideHttpClientTesting()] });
    http = TestBed.inject(HttpTestingController);
  });
  afterEach(() => http.verify());

  async function render(mine: object[], choosing = false) {
    const fixture = TestBed.createComponent(MyRewards);
    const page = fixture.nativeElement as HTMLElement;
    const shown = vi.fn();
    page.scrollIntoView = shown;
    let taken = 0;
    fixture.componentInstance.taken.subscribe(() => taken++);
    fixture.componentRef.setInput('choosing', choosing);
    const update = async (list: object[]) => {
      fixture.detectChanges();
      http.expectOne('/api/me/rewards').flush(list);
      await settle();
      fixture.detectChanges();
    };
    await update(mine);
    const pick = (session: string) => {
      const select = page.querySelector('select')!;
      select.value = session;
      select.dispatchEvent(new Event('change'));
      fixture.detectChanges();
      page.querySelector('form')!.dispatchEvent(new Event('submit'));
    };
    return { fixture, update, page, pick, shown, taken: () => taken };
  }

  it('is not there until they have one', async () => {
    expect((await render([])).page.textContent?.trim()).toBe('');
  });

  it('shows the one to choose first, brought into view from the e-mail', async () => {
    const { page, shown } = await render([given, open, { ...open, id: 'r3', state: 'EXPIRED', sessions: [] }], true);
    expect([...page.querySelectorAll('li')].map(l => l.getAttribute('data-reward'))).toEqual(['r2', 'r1', 'r3']);
    expect(page.querySelector('[data-reward=r1]')?.textContent).toContain('Yearly: 1 month');
    expect(page.querySelector('[data-reward=r3]')?.textContent).toContain('Not chosen in time');
    expect(page.querySelectorAll('form')).toHaveLength(1);
    expect(shown).toHaveBeenCalledTimes(1);
    expect((await render([given], true)).shown).not.toHaveBeenCalled();
  });

  it('takes the session chosen', async () => {
    const { update, page, pick, taken } = await render([open]);
    expect(page.querySelector<HTMLButtonElement>('form button')!.disabled).toBe(true);
    page.querySelector('form')!.dispatchEvent(new Event('submit'));
    pick('yoga');
    const call = http.expectOne('/api/me/rewards/r2/choice');
    expect(call.request.body).toEqual({ session: 'yoga' });
    call.flush(null);
    await settle();
    await update([{ ...open, state: 'GIVEN', name: 'Yoga', from: '2026-12-27', to: '2027-01-26', sessions: [] }]);
    expect(taken()).toBe(1);
    expect(page.querySelector('[role=status]')?.textContent).toBe('Yoga is yours: book it within a month.');
    expect(page.querySelector('form')).toBeNull();
    expect(page.querySelector('li')?.textContent).toContain('Free session: Yoga');
  });

  it('says why a session is refused, the choice kept', async () => {
    const { update, page, pick, taken } = await render([open]);
    pick('zumba');
    http.expectOne('/api/me/rewards/r2/choice').flush({ code: 'FreePassAlreadyHeld' }, { status: 409, statusText: 'Conflict' });
    await settle();
    await update([open]);
    expect(page.querySelector('[role=alert]')?.textContent).toContain('choose another one');
    expect(page.querySelector('select')!.value).toBe('zumba');
    expect(taken()).toBe(0);
  });

  it('says that they cannot be read to who comes to choose one only', async () => {
    for (const choosing of [true, false]) {
      const fixture = TestBed.createComponent(MyRewards);
      const page = fixture.nativeElement as HTMLElement;
      page.scrollIntoView = vi.fn();
      fixture.componentRef.setInput('choosing', choosing);
      fixture.detectChanges();
      http.expectOne('/api/me/rewards').flush(null, { status: 502, statusText: 'Bad Gateway' });
      await settle();
      fixture.detectChanges();
      if (!choosing) { expect(page.textContent?.trim()).toBe(''); continue; }
      expect(page.querySelector('[role=alert]')?.textContent).toContain('Your rewards cannot be read for now.');
      page.querySelector<HTMLButtonElement>('[role=alert] button')!.click();
      fixture.detectChanges();
      TestBed.tick();
      http.expectOne('/api/me/rewards').flush([open]);
      await settle();
      fixture.detectChanges();
      expect(page.querySelector('select')).not.toBeNull();
    }
  });
});
