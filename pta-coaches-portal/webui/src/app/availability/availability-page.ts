import { Component, inject, signal } from '@angular/core';

import { problemDetail, time } from '../api';
import { Key, t } from '../i18n/i18n';
import { Availability, AvailabilityService, Day, DaysOff, Format, Hours } from './availability.service';

export const DAYS: Day[] = ['MONDAY', 'TUESDAY', 'WEDNESDAY', 'THURSDAY', 'FRIDAY', 'SATURDAY', 'SUNDAY'];
export const FORMATS: Format[] = ['HOME', 'GYM', 'REMOTE'];

/**
 * When the coach takes appointments: opening hours per day of the week (with the formats taken then), days off, and
 * how appointments are spaced and booked. Saved as a whole.
 */
@Component({
  selector: 'pta-availability-page',
  templateUrl: './availability-page.html',
})
export class AvailabilityPage {
  private readonly service = inject(AvailabilityService);

  protected readonly draft = signal<Availability | null>(null);
  protected readonly loadError = signal<string | null>(null);
  protected readonly error = signal<string | null>(null);
  protected readonly saved = signal(false);
  protected readonly saving = signal(false);
  protected readonly days = DAYS;
  protected readonly t = t;

  protected dayName(day: Day): string {
    return t(`days.${day}` as Key);
  }

  protected formatName(format: Format): string {
    return t(`formats.${format}` as Key);
  }
  protected readonly formats = FORMATS;
  /** how often appointments may start: the usual choices, and the one kept when it is another */
  protected readonly steps = signal([15, 30, 45, 60]);

  constructor() {
    this.service.get()
      .then(a => this.draft.set(this.normalized(a)))
      .catch(e => this.loadError.set(problemDetail(e)));
  }

  private normalized(a: Availability): Availability {
    if (a.stepMinutes > 0 && !this.steps().includes(a.stepMinutes)) this.steps.update(s => [...s, a.stepMinutes].sort((x, y) => x - y));
    return {
      ...a,
      week: a.week.map(h => ({ ...h, from: time(h.from), to: time(h.to), formats: h.formats ?? [] })),
      daysOff: a.daysOff.map(d => ({ ...d, note: d.note ?? '' })),
      homeAreas: a.homeAreas ?? [],
    };
  }

  private change(update: (a: Availability) => Availability) {
    const current = this.draft();
    if (!current) return;
    this.draft.set(update(current));
    this.saved.set(false);
  }

  // opening hours

  protected addHours() {
    this.change(a => ({ ...a, week: [...a.week, { day: 'MONDAY', from: '08:00', to: '12:00', formats: [] }] }));
  }

  protected removeHours(index: number) {
    this.change(a => ({ ...a, week: a.week.filter((_, i) => i !== index) }));
  }

  protected setHours(index: number, changes: Partial<Hours>) {
    this.change(a => ({ ...a, week: a.week.map((h, i) => (i === index ? { ...h, ...changes } : h)) }));
  }

  protected toggleFormat(index: number, format: Format, on: boolean) {
    const formats = this.draft()!.week[index].formats;
    this.setHours(index, { formats: on ? [...formats, format] : formats.filter(f => f !== format) });
  }

  // days off

  protected addDaysOff() {
    this.change(a => ({ ...a, daysOff: [...a.daysOff, { from: '', to: '', note: '' }] }));
  }

  protected removeDaysOff(index: number) {
    this.change(a => ({ ...a, daysOff: a.daysOff.filter((_, i) => i !== index) }));
  }

  protected setDaysOff(index: number, changes: Partial<DaysOff>) {
    this.change(a => ({ ...a, daysOff: a.daysOff.map((d, i) => (i === index ? { ...d, ...changes } : d)) }));
  }

  // how appointments are booked

  protected setNumber(field: 'bufferMinutes' | 'stepMinutes', value: string) {
    this.change(a => ({ ...a, [field]: Math.max(0, Number(value) || 0) }));
  }

  protected setNoticeHours(value: string) {
    this.change(a => ({ ...a, noticeMinutes: Math.round(Math.max(0, Number(value) || 0) * 60) }));
  }

  protected noticeHours(a: Availability): number {
    return a.noticeMinutes / 60;
  }

  protected setHomeAreas(value: string) {
    this.change(a => ({ ...a, homeAreas: value.split(/[,\s]+/).map(v => v.trim()).filter(v => v.length > 0) }));
  }

  protected async save() {
    const draft = this.draft();
    if (!draft) return;
    this.saving.set(true);
    this.error.set(null);
    try {
      const saved = await this.service.save({
        ...draft,
        daysOff: draft.daysOff.map(d => ({ from: d.from, to: d.to || d.from, note: d.note || null })),
      });
      this.draft.set(this.normalized(saved));
      this.saved.set(true);
    } catch (e) {
      this.error.set(problemDetail(e));
    } finally {
      this.saving.set(false);
    }
  }
}
