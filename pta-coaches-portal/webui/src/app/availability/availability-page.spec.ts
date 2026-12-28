import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';

import { Availability } from './availability.service';
import { AvailabilityPage } from './availability-page';

describe('AvailabilityPage', () => {
  let http: HttpTestingController;

  const lea: Availability = {
    week: [{ day: 'SATURDAY', from: '09:00:00', to: '13:00:00', formats: ['HOME', 'GYM'] }],
    daysOff: [{ from: '2026-12-24', to: '2026-12-26', note: 'Christmas' }],
    bufferMinutes: 30, noticeMinutes: 720, stepMinutes: 30, homeAreas: ['10'],
  };

  async function render(availability: Availability) {
    const fixture = TestBed.createComponent(AvailabilityPage);
    fixture.detectChanges();
    http.expectOne('/api/availability').flush(availability);
    await fixture.whenStable();
    fixture.detectChanges();
    return fixture;
  }

  function set(element: Element | null, value: string) {
    const input = element as HTMLInputElement | HTMLSelectElement;
    input.value = value;
    input.dispatchEvent(new Event('change'));
  }

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    http = TestBed.inject(HttpTestingController);
  });

  it('shows the opening hours, days off and booking rules', async () => {
    const page = (await render(lea)).nativeElement as HTMLElement;
    const row = page.querySelector('.hours-row')!;
    expect((row.querySelector('select') as HTMLSelectElement).value).toBe('SATURDAY');
    expect((row.querySelector('input[type="time"]') as HTMLInputElement).value).toBe('09:00');
    const checked = [...row.querySelectorAll<HTMLInputElement>('input[type="checkbox"]')].filter(c => c.checked)
      .map(c => c.parentElement?.textContent?.trim());
    expect(checked).toEqual(['At home', 'In the gym']);
    expect(page.textContent).toContain('Days off');
    expect([...page.querySelectorAll<HTMLInputElement>('input')].some(i => i.value === 'Christmas')).toBe(true);
    expect([...page.querySelectorAll<HTMLInputElement>('input[type="number"]')].map(i => i.value)).toEqual(['30', '12']);
  });

  it('shows how often appointments start when it is none of the usual choices', async () => {
    const page = (await render({ ...lea, stepMinutes: 20 })).nativeElement as HTMLElement;
    const step = page.querySelector<HTMLSelectElement>('.form select')!;
    expect(step.value).toBe('20');
    expect([...step.options].map(o => o.value)).toEqual(['15', '20', '30', '45', '60']);
  });

  it('saves the changes as a whole', async () => {
    const fixture = await render(lea);
    const page = fixture.nativeElement as HTMLElement;
    [...page.querySelectorAll('button')].find(b => b.textContent === 'Add opening hours')!.click();
    fixture.detectChanges();
    const rows = page.querySelectorAll('.availability-section')[0].querySelectorAll('.hours-row');
    expect(rows.length).toBe(2);
    set(rows[1].querySelector('select'), 'TUESDAY');
    const times = rows[1].querySelectorAll('input[type="time"]');
    set(times[0], '17:00');
    set(times[1], '20:00');
    const online = [...rows[1].querySelectorAll<HTMLInputElement>('input[type="checkbox"]')][2];
    online.checked = true;
    online.dispatchEvent(new Event('change'));
    set(page.querySelectorAll('input[type="number"]')[1], '24');
    fixture.detectChanges();

    (page.querySelector('button[type="submit"]') as HTMLButtonElement).click();
    const put = http.expectOne('/api/availability');
    expect(put.request.method).toBe('PUT');
    expect(put.request.body.week).toEqual([
      { day: 'SATURDAY', from: '09:00', to: '13:00', formats: ['HOME', 'GYM'] },
      { day: 'TUESDAY', from: '17:00', to: '20:00', formats: ['REMOTE'] },
    ]);
    expect(put.request.body.noticeMinutes).toBe(1440);
    expect(put.request.body.daysOff).toEqual([{ from: '2026-12-24', to: '2026-12-26', note: 'Christmas' }]);
    put.flush(put.request.body);
    await fixture.whenStable();
    fixture.detectChanges();
    expect(page.querySelector('[role="status"]')?.textContent).toBe('Saved.');
  });

  it('says why it was not saved', async () => {
    const fixture = await render({ ...lea, week: [] });
    const page = fixture.nativeElement as HTMLElement;
    expect(page.querySelector('.empty')?.textContent).toContain('cannot book appointments');
    (page.querySelector('button[type="submit"]') as HTMLButtonElement).click();
    http.expectOne('/api/availability')
      .flush({ detail: 'The availability needs opening hours ending after they start.' }, { status: 422, statusText: 'Unprocessable' });
    await fixture.whenStable();
    fixture.detectChanges();
    expect(page.querySelector('[role="alert"]')?.textContent).toContain('ending after they start');
  });
});
