import { Component, computed, effect, inject, input, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';

import { day, moment, plusDays, problemDetail, time, today } from '../api';
import { t, tp } from '../i18n/i18n';
import { SortHeader, Sorting } from '../sort';
import { BookingRow, SessionInput, SessionsService } from './sessions.service';

/**
 * A session to schedule or change: its article (on creation), title, day and time, location, seats, instructor,
 * venue and note; and, for an existing session, who is booked, pre-booked or waiting. A session can be cancelled.
 */
@Component({
  selector: 'pta-session-form-page',
  imports: [ReactiveFormsModule, RouterLink, SortHeader],
  templateUrl: './session-form-page.html',
})
export class SessionFormPage {
  protected readonly service = inject(SessionsService);
  private readonly router = inject(Router);
  private readonly fb = inject(FormBuilder).nonNullable;

  /** The session's id from the route; undefined for a new session. */
  readonly id = input<string>();

  protected readonly isNew = computed(() => !this.id());
  protected readonly loading = signal(false);
  protected readonly busy = signal(false);
  protected readonly error = signal('');
  protected readonly saved = signal('');
  protected readonly bookings = signal<BookingRow[]>([]);
  protected readonly bookingSorting = new Sorting<BookingRow>('session-bookings', {
    participant: (b) => b.participantName || b.participantId, status: (b) => `${b.status}${String(b.position ?? 0).padStart(4, '0')}`,
    bookedAt: (b) => b.bookedAt,
  });
  protected readonly sortedBookings = computed(() => this.bookingSorting.sort(this.bookings()));

  protected readonly form = this.fb.group({
    articleId: [''],
    title: ['', Validators.required],
    day: [plusDays(today(), 1), Validators.required],
    start: ['18:00', Validators.required],
    stop: ['19:00', Validators.required],
    location: ['', Validators.required],
    minSeats: [null as number | null],
    maxSeats: [null as number | null],
    instructorId: [''],
    venueId: [''],
    note: [''],
  });

  protected day = day;
  protected moment = moment;
  protected readonly t = t;

  protected statusLabel(status: BookingRow['status']): string {
    return t(status === 'DONE' ? 'session.statusDone' : status === 'PREBOOKED' ? 'session.statusPrebooked' : 'session.statusWaiting');
  }

  constructor() {
    // a new session takes its article's name as title, until the title is typed
    this.form.controls.articleId.valueChanges.subscribe(articleId => {
      const article = this.service.articles.value().find(a => a.id === articleId);
      if (article && !this.form.controls.title.dirty) this.form.controls.title.setValue(article.name);
    });
    effect(() => {
      const id = this.id();
      if (id) void this.load(id);
    });
  }

  private async load(id: string) {
    this.loading.set(true);
    this.error.set('');
    try {
      const view = await this.service.get(id);
      const s = view.session;
      this.form.patchValue({
        articleId: view.articleId, title: s.title, day: s.day, start: time(s.start), stop: time(s.stop), location: s.location,
        minSeats: s.minSeats ?? null, maxSeats: s.maxSeats ?? null, instructorId: view.instructorId ?? '',
        venueId: view.venueId ?? '', note: view.note ?? '',
      });
      this.form.controls.articleId.disable();
      this.bookings.set(view.bookings);
    } catch (e) {
      this.error.set(problemDetail(e));
    } finally {
      this.loading.set(false);
    }
  }

  protected async save() {
    const v = this.form.getRawValue();
    if (this.form.invalid || (this.isNew() && !v.articleId)) {
      this.form.markAllAsTouched();
      this.error.set(t('session.required'));
      return;
    }
    const input: SessionInput = {
      articleId: this.isNew() ? v.articleId : undefined, title: v.title, day: v.day, start: seconds(v.start), stop: seconds(v.stop),
      location: v.location, minSeats: v.minSeats, maxSeats: v.maxSeats, instructorId: v.instructorId || null,
      venueId: v.venueId || null, note: v.note || null,
    };
    await this.run(async () => {
      const session = await this.service.save(this.id(), input);
      this.saved.set(t('session.saved', { title: session.title, day: day(session.day) }));
      if (this.isNew()) await this.router.navigate(['/sessions', session.id]);
      // a higher maximum gives seats to the waiting list: show who got one
      else this.bookings.set((await this.service.get(session.id)).bookings);
    });
  }

  protected async cancel() {
    const booked = this.bookings().length;
    const warning = booked > 0 ? ` ${tp('session.tellThem', booked)}` : '';
    if (!confirm(`${t('session.confirmCancel')}${warning}`)) return;
    await this.run(async () => {
      await this.service.remove(this.id()!);
      await this.router.navigate(['/sessions']);
    });
  }

  private async run(action: () => Promise<void>) {
    this.busy.set(true);
    this.error.set('');
    this.saved.set('');
    try {
      await action();
    } catch (e) {
      this.error.set(problemDetail(e));
    } finally {
      this.busy.set(false);
    }
  }
}

/** 18:00 → 18:00:00 */
function seconds(value: string): string {
  return value.length === 5 ? `${value}:00` : value;
}
