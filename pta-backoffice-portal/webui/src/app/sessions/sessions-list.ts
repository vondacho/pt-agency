import { Component, computed, ElementRef, inject, input, model, output, resource, signal, viewChild } from '@angular/core';
import { Router, RouterLink } from '@angular/router';

import { day, problemDetail, time } from '../api';
import { t, tp } from '../i18n/i18n';
import { SortHeader, Sorting } from '@pta/webui-kit/sort';
import { availabilityLabel, clientOf, isToAssign, isTraining, oneTo, placeOf } from './availability';
import { Candidate, Instructor, Session, SessionsService } from './sessions.service';

/** A week of sessions as a table, with their seats. Those without an instructor are marked, can be shown alone, and are
 * given one here; the client of a personal training is told of it, with a word if staff like. */
@Component({
  selector: 'pta-sessions-list',
  imports: [RouterLink, SortHeader],
  templateUrl: './sessions-list.html',
})
export class SessionsList {
  private readonly service = inject(SessionsService);
  private readonly router = inject(Router);

  /** The week's sessions. */
  readonly sessions = input.required<Session[]>();
  readonly from = input.required<string>();
  readonly to = input.required<string>();
  /** only the sessions without an instructor */
  readonly onlyToAssign = model(false);
  /** An instructor was given: the sessions should be read again. */
  readonly changed = output<void>();

  /** Day: the days one way or the other; any other column: the sessions of each day in its order. */
  protected readonly sorting = new Sorting<Session>('sessions', {
    day: (s) => s.day, time: (s) => s.start, session: (s) => s.title, instructor: (s) => s.instructor,
    location: (s) => placeOf(s), seats: (s) => s.bookedSeats, status: (s) => !s.confirmed,
  }, { column: 'day' });
  protected readonly toAssign = computed(() => this.sessions().filter(isToAssign).length);
  protected readonly instructors = this.service.instructors;
  /** Those free for each session without an instructor, best first; read again with the week, as each assignment counts. */
  private readonly proposals = resource({
    params: () => this.toAssign() ? { from: this.from(), to: this.to(), week: this.sessions() } : undefined,
    loader: ({ params }) => this.service.proposals(params.from, params.to),
  });
  private readonly candidates = computed(() =>
    new Map((this.proposals.hasValue() ? this.proposals.value() : []).map(p => [p.session, p.candidates])));
  /** the instructor chosen for a session, before it is confirmed */
  protected readonly choice = signal<{ session: string; instructor: string } | null>(null);
  protected readonly busy = signal(false);
  protected readonly error = signal('');
  protected readonly done = signal('');

  /** The week's sessions grouped by day. */
  protected readonly days = computed(() => {
    const sessions = this.sessions().filter(s => !this.onlyToAssign() || isToAssign(s));
    const byDay = new Map<string, Session[]>();
    for (const s of sessions) byDay.set(s.day, [...(byDay.get(s.day) ?? []), s]);
    const groups = [...byDay.entries()].map(([d, list]) => ({ day: d, sessions: list })).sort((a, b) => a.day.localeCompare(b.day));
    if (this.sorting.column() === 'day' || !this.sorting.column()) {
      return this.sorting.direction() === 'descending' ? groups.reverse() : groups;
    }
    return groups.map((g) => ({ ...g, sessions: this.sorting.sort(g.sessions) }));
  });

  /** the personal training whose client is about to be told, while the dialog is open */
  protected readonly telling = signal<Session | null>(null);
  protected readonly word = signal('');
  private readonly dialog = viewChild<ElementRef<HTMLDialogElement>>('tell');

  protected readonly client = clientOf;
  protected readonly place = placeOf;
  protected readonly toBeAssigned = isToAssign;
  protected readonly training = isTraining;
  protected readonly label = availabilityLabel;
  protected day = day;
  protected readonly t = t;
  protected time = time;

  /** Undefined while unknown: every instructor is then offered alike. */
  protected free(session: Session): Candidate[] | undefined {
    return this.candidates().get(session.id);
  }

  protected notFree(session: Session): Instructor[] {
    const free = new Set(this.free(session)?.map(c => c.id));
    return this.instructors.value().filter(i => !free.has(i.id));
  }

  /** What the order comes from, in words. */
  protected why(c: Candidate): string {
    return `${c.rating == null ? t('proposal.unrated') : `${c.rating}/5`}, ${tp('proposal.sessions', c.sessions)}`;
  }

  protected chosen(session: Session, instructor: string): boolean {
    const choice = this.choice();
    return choice?.session === session.id && choice.instructor === instructor;
  }

  protected choose(session: Session, instructor: string) {
    this.choice.set(instructor ? { session: session.id, instructor } : null);
  }

  /** Whose training it is, and who is to lead it, for the question. */
  protected who(session: Session) {
    return { name: clientOf(session) || t('training.client'), coach: this.instructors.value().find(i => i.id === this.choice()?.instructor)?.name ?? '' };
  }

  /** Assigns at once what nobody is told of; otherwise asks for a word to the client first. */
  protected give(session: Session, following: boolean) {
    if (!isTraining(session) || new Date(`${session.day}T${session.start}`) <= new Date()) return this.assign(session, following);
    this.error.set('');
    this.word.set('');
    this.telling.set(session);
    this.dialog()?.nativeElement.showModal();
    return undefined;
  }

  protected close() {
    this.dialog()?.nativeElement.close();
  }

  /** The dialog is closed, whatever closed it. */
  protected closed() {
    this.telling.set(null);
    this.error.set('');
  }

  protected async assign(session: Session, following: boolean, word: string | null = null) {
    const choice = this.choice();
    if (choice?.session !== session.id) return;
    this.busy.set(true);
    this.error.set('');
    this.done.set('');
    try {
      const changed = await this.service.assign(session.id, choice.instructor, following, word);
      if (this.telling()) this.close();
      if (!changed) return;
      const name = this.instructors.value().find(i => i.id === choice.instructor)?.name ?? '';
      this.done.set(tp('assign.done', changed.length, { name, title: session.title, day: day(session.day) }));
      this.choice.set(null);
      this.changed.emit();
    } catch (e) {
      this.error.set(problemDetail(e));
    } finally {
      this.busy.set(false);
    }
  }

  protected open(session: Session) {
    this.router.navigate(['/sessions', session.id]);
  }

  protected seats(s: Session): string {
    if (isTraining(s)) return oneTo(s);
    return s.maxSeats == null ? t('common.booked', { n: s.bookedSeats }) : `${s.bookedSeats} / ${s.maxSeats}`;
  }
}
