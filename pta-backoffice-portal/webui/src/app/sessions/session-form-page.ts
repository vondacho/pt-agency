import { Component, computed, effect, ElementRef, inject, input, signal, viewChild } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';

import { day, moment, plusDays, problemDetail, time, today } from '../api';
import { t, tp } from '../i18n/i18n';
import { SortHeader, Sorting } from '@pta/webui-kit/sort';
import { MAX_SESSIONS, repeatedDates, weekdayOf, weekdayNames } from './repeat';
import { clientOf, clock } from './availability';
import { BookingRow, Following, Format, Session, SessionInput, SessionsService } from './sessions.service';

/**
 * A session to schedule or change: its article (on creation), title, day and time, location, seats, instructor,
 * venue and note, repeated on other days if asked (a series, see repeat.ts); and, for an existing session, who is booked, pre-booked or waiting. A session can be cancelled.
 * A session of a series is changed or cancelled alone, or with the following ones. Cancelling it, or moving it once
 * booked, first asks for a word to the clients, who are told by e-mail.
 * A client's personal training is what they booked: only when, with whom and the note change, and nothing while they are
 * paying for it. Its client is told of another instructor too.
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
    location: [''],
    minSeats: [null as number | null],
    maxSeats: [null as number | null],
    instructorId: [''],
    venueId: [''],
    note: [''],
  });

  /** a new session: repeated on these weekdays (0: Monday) every so many weeks, but for the days skipped */
  protected readonly max = MAX_SESSIONS;
  protected readonly repeats = signal(false);
  protected readonly every = signal(1);
  protected readonly ends = signal<'count' | 'until'>('count');
  protected readonly count = signal(10);
  protected readonly until = signal(plusDays(today(), 90));
  protected readonly skipped = signal<string[]>([]);
  private readonly firstDay = signal(this.form.controls.day.value);
  /** null: the first day's own weekday */
  private readonly chosenWeekdays = signal<number[] | null>(null);
  protected readonly weekdays = computed(() => this.chosenWeekdays() ?? [weekdayOf(this.firstDay())]);
  protected readonly weekdayNames = computed(() => weekdayNames());
  protected readonly dates = computed(() => repeatedDates(this.firstDay(), this.weekdays(), this.every(),
    this.ends() === 'count' ? { count: this.count() } : { until: this.until() }));
  protected readonly chosen = computed(() => this.dates().filter(d => !this.skipped().includes(d)));

  /** the session, when it is a client's personal training */
  protected readonly training = signal<Session | null>(null);
  protected readonly client = clientOf;
  protected readonly clock = clock;
  protected time = time;

  /** the later sessions of its series, and whether they are changed or cancelled too */
  protected readonly following = signal<Following[]>([]);
  protected readonly withFollowing = signal(false);

  /** the session as it was loaded or last saved: when, where and with whom */
  private readonly planned = signal({ day: '', start: '', stop: '', location: '', venueId: '', instructorId: '' });
  /** what the dialog asks about, while it is open */
  protected readonly telling = signal<'cancel' | 'move' | 'coach' | null>(null);
  protected readonly word = signal('');
  private readonly dialog = viewChild<ElementRef<HTMLDialogElement>>('tell');
  /** how many bookings it is about, waiting ones too */
  protected readonly concerned = computed(() =>
    this.bookings().length + (this.withFollowing() ? this.following().reduce((sum, f) => sum + f.booked, 0) : 0));
  protected readonly toCall = computed(() => this.bookings().filter(b => b.unreachable).map(b => b.participantName || b.participantId).join(', '));
  /** nobody is told of a session which has started */
  protected readonly started = signal(false);
  protected readonly told = computed(() => this.concerned() > 0 && (!this.started() || this.withFollowing()));

  protected day = day;
  protected moment = moment;
  protected readonly t = t;
  protected readonly tp = tp;

  protected statusLabel(status: BookingRow['status']): string {
    return t(status === 'DONE' ? 'session.statusDone' : status === 'PREBOOKED' ? 'session.statusPrebooked' : 'session.statusWaiting');
  }

  constructor() {
    // a new session takes its article's name as title, until the title is typed
    this.form.controls.articleId.valueChanges.subscribe(articleId => {
      const article = this.service.articles.value().find(a => a.id === articleId);
      if (article && !this.form.controls.title.dirty) this.form.controls.title.setValue(article.name);
    });
    this.form.controls.day.valueChanges.subscribe(value => this.firstDay.set(value));
    effect(() => {
      const id = this.id();
      if (id) void this.load(id);
    });
  }

  protected toggleWeekday(weekday: number) {
    const current = this.weekdays();
    this.chosenWeekdays.set(current.includes(weekday) ? current.filter(w => w !== weekday) : [...current, weekday]);
  }

  protected toggleDate(date: string) {
    this.skipped.update(all => all.includes(date) ? all.filter(d => d !== date) : [...all, date]);
  }

  private async load(id: string) {
    this.loading.set(true);
    this.error.set('');
    try {
      const view = await this.service.get(id);
      const s = view.session;
      this.form.patchValue({
        articleId: view.articleId, title: s.title, day: s.day, start: time(s.start), stop: time(s.stop),
        // at the venue, without a room: the location is the venue's name
        location: s.location === view.venueName ? '' : s.location,
        minSeats: s.minSeats ?? null, maxSeats: s.maxSeats ?? null, instructorId: view.instructorId ?? '',
        venueId: view.venueId ?? '', note: view.note ?? '',
      });
      this.training.set(s.format ? s : null);
      this.form.controls.articleId.disable();
      this.bookings.set(view.bookings);
      this.following.set(view.following ?? []);
      this.planned.set(this.arranged());
    } catch (e) {
      this.error.set(problemDetail(e));
    } finally {
      this.loading.set(false);
    }
  }

  private arranged() {
    const { day, start, stop, location, venueId, instructorId } = this.form.getRawValue();
    return { day, start, stop, location: location.trim(), venueId, instructorId };
  }

  /** The dialog is about a change, not about cancelling. */
  protected changing(): boolean {
    return this.telling() === 'move' || this.telling() === 'coach';
  }

  protected formatKey(format: Format) {
    return `training.formats.${format}` as const;
  }

  /** Someone else is to lead a personal training: its client expects a person. */
  private givesAnother(): boolean {
    const { instructorId } = this.arranged();
    return this.training() != null && instructorId !== '' && instructorId !== this.planned().instructorId;
  }

  private moves(): boolean {
    const was = this.planned();
    const is = this.arranged();
    return (Object.keys(was) as (keyof typeof was)[]).some(k => k !== 'instructorId' && was[k] !== is[k]);
  }

  protected ask(what: 'cancel' | 'move' | 'coach') {
    this.error.set('');
    this.saved.set('');
    this.word.set('');
    this.started.set(new Date(`${this.planned().day}T${this.planned().start}`) <= new Date());
    this.telling.set(what);
    this.dialog()?.nativeElement.showModal();
  }

  protected close() {
    this.dialog()?.nativeElement.close();
  }

  /** The dialog is closed, whatever closed it. */
  protected closed() {
    this.telling.set(null);
    // said in it, about its word
    this.error.set('');
  }

  protected async confirmed() {
    const word = this.word().trim() || null;
    if (this.telling() === 'cancel') await this.cancel(word);
    else await this.change(word);
  }

  protected async save() {
    const v = this.form.getRawValue();
    if (this.form.invalid || (this.isNew() && !v.articleId) || !(v.location.trim() || v.venueId)) {
      this.form.markAllAsTouched();
      this.error.set(t('session.required'));
      return;
    }
    if (this.isNew() && this.repeats()) {
      const days = this.chosen();
      if (!days.length || this.dates().length > MAX_SESSIONS) {
        this.error.set(days.length ? t('repeat.tooMany', { n: MAX_SESSIONS }) : t('repeat.noDay'));
        return;
      }
      await this.run(async () => {
        const sessions = await this.service.saveSeries(this.input(), days);
        if (sessions) await this.router.navigate(['/sessions', sessions[0].id]);
      });
      return;
    }
    if (!this.isNew() && this.concerned() > 0 && (this.moves() || this.givesAnother())) {
      this.ask(this.moves() ? 'move' : 'coach');
      return;
    }
    await this.change(null);
  }

  private input(): SessionInput {
    const v = this.form.getRawValue();
    return {
      articleId: this.isNew() ? v.articleId : undefined, title: v.title, day: v.day, start: seconds(v.start), stop: seconds(v.stop),
      location: v.location.trim() || null, minSeats: v.minSeats, maxSeats: v.maxSeats, instructorId: v.instructorId || null,
      venueId: v.venueId || null, note: v.note || null,
    };
  }

  private async change(word: string | null) {
    await this.run(async () => {
      const session = await this.service.save(this.id(), word ? { ...this.input(), word } : this.input(), this.withFollowing());
      this.close();
      if (!session) return;
      this.planned.set(this.arranged());
      this.saved.set(t('session.saved', { title: session.title, day: day(session.day) }));
      if (this.isNew()) await this.router.navigate(['/sessions', session.id]);
      // a higher maximum gives seats to the waiting list: show who got one
      else {
        const view = await this.service.get(session.id);
        this.bookings.set(view.bookings);
        this.following.set(view.following ?? []);
      }
    });
  }

  private async cancel(word: string | null) {
    await this.run(async () => {
      await this.service.cancel(this.id()!, this.withFollowing(), word);
      this.close();
      await this.router.navigate(['/sessions'], { queryParams: this.service.lastView() });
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
