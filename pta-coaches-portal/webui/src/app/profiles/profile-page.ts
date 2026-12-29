import { HttpErrorResponse } from '@angular/common/http';
import { Component, computed, effect, inject, signal } from '@angular/core';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';

import { moment, problemDetail } from '../api';
import { AuthService } from '../auth/auth.service';
import { Key, lang, t } from '../i18n/i18n';
import { inLang, Level, LibraryService, Vocabulary } from '../library/library.service';
import { Program, ProgramsService } from '../programs/programs.service';
import { ClientProfile, ProfilesService, Review } from './profiles.service';

type Group = 'goals' | 'equipment' | 'conditions';

/**
 * A client's training profile: their answers, a doctor first when they said yes to a health question, the history of
 * its versions, how the library fits them — and the coach's review, completing it.
 */
@Component({
  selector: 'pta-profile-page',
  imports: [RouterLink],
  templateUrl: './profile-page.html',
})
export class ProfilePage {
  private readonly service = inject(ProfilesService);
  private readonly library = inject(LibraryService);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly programsService = inject(ProgramsService);
  protected readonly t = t;
  protected readonly lang = lang;
  protected readonly moment = moment;
  protected readonly inLang = inLang;

  private readonly customer = this.route.snapshot.paramMap.get('customer')!;
  private readonly business = this.route.snapshot.queryParamMap.get('business');

  protected readonly vocabulary = signal<Vocabulary | null>(null);
  protected readonly profile = signal<ClientProfile | null>(null);
  protected readonly draft = signal<Review | null>(null);
  protected readonly error = signal<string | null>(null);
  protected readonly status = signal<'idle' | 'saving' | 'saved' | 'changed' | { error: string }>('idle');
  /** The client is of the business whose workspace this is: named (from the agenda) or not. */
  private readonly auth = inject(AuthService);
  protected readonly here = computed(() => !this.business || this.business === this.auth.me()?.business?.id);
  /** The client's programmes and the templates: in the workspace's own business only. */
  protected readonly programs = signal<Program[] | null>(null);
  protected readonly templates = signal<Program[]>([]);
  protected readonly programsUnreadable = signal(false);
  /** why no programme was started from a template */
  protected readonly copyError = signal<string | null>(null);

  /** The health questions answered yes. */
  protected readonly yeses = computed(() =>
    Object.entries(this.profile()?.anamnesis?.screening ?? {}).filter(([, yes]) => yes).map(([q]) => q));
  protected readonly flagged = computed(() => (this.profile()?.fittings ?? []).filter(f => f.flags.length));
  protected readonly suitable = computed(() => (this.profile()?.fittings ?? []).filter(f => f.suitable).length);
  protected readonly otherwise = computed(() => (this.profile()?.fittings ?? []).filter(f => !f.flags.length && !f.suitable).length);

  constructor() {
    Promise.all([this.library.vocabulary(), this.service.profile(this.customer, this.business)])
      .then(([v, p]) => {
        this.vocabulary.set(v);
        this.show(p);
      })
      .catch(e => this.error.set(problemDetail(e)));
    effect(() => {
      if (this.here()) this.readPrograms();
    });
  }

  protected async readPrograms() {
    this.programsUnreadable.set(false);
    try {
      const [mine, templates] = await Promise.all([this.programsService.list({ customer: this.customer }), this.programsService.list({ templates: true })]);
      this.programs.set(mine);
      this.templates.set(templates);
    } catch {
      this.programsUnreadable.set(true);
    }
  }

  /** A draft for the client, from a template. */
  protected async fromTemplate(choice: HTMLSelectElement) {
    if (!choice.value) return;
    this.copyError.set(null);
    try {
      const copy = await this.programsService.copy(choice.value, this.customer);
      await this.router.navigate(['/programs', copy.id]);
    } catch (e) {
      this.copyError.set(problemDetail(e));
      // the same one can be chosen again
      choice.value = '';
    }
  }

  protected programStatus(p: Program): string {
    return t(`programs.status.${p.status}` as Key);
  }

  private show(p: ClientProfile) {
    this.profile.set(p);
    const a = p.anamnesis;
    this.draft.set(a ? {
      goals: a.goals, level: a.level, sessionsPerWeek: a.sessionsPerWeek ?? null, minutesPerSession: a.minutesPerSession ?? null,
      equipment: a.equipment.filter(e => e !== 'NONE'), conditions: a.conditions, injuries: a.injuries ?? null,
      medications: a.medications ?? null, notes: a.notes ?? null, reviewNotes: a.review?.notes ?? null,
      read: { version: a.version, submittedAt: a.submittedAt },
    } : null);
  }

  protected word(group: 'levels' | 'goals' | 'equipment' | 'contraindications', value: string): string {
    return t(`library.${group}.${value}` as Key);
  }

  protected question(q: string): string {
    return t(`profiles.questions.${q}` as Key);
  }

  protected joined(group: 'goals' | 'equipment' | 'contraindications', values: string[]): string {
    return values.map(v => this.word(group, v)).join(', ');
  }

  protected set(changes: Partial<Review>) {
    this.draft.update(d => (d ? { ...d, ...changes } : d));
    if (this.status() !== 'changed') this.status.set('idle');
  }

  protected toggle(group: Group, value: string, on: boolean) {
    const current = this.draft()![group];
    this.set({ [group]: on ? [...current, value] : current.filter(v => v !== value) } as Partial<Review>);
  }

  protected text(value: string): string | null {
    return value.trim() ? value : null;
  }

  protected number(value: string): number | null {
    return value === '' ? null : Number(value);
  }

  protected level(value: string) {
    this.set({ level: value as Level });
  }

  protected async review() {
    const d = this.draft();
    if (!d) return;
    this.status.set('saving');
    try {
      // an empty text clears it (absent would keep it)
      await this.service.review(this.customer, { ...d, injuries: d.injuries ?? '', medications: d.medications ?? '', notes: d.notes ?? '' }, this.business);
      this.show(await this.service.profile(this.customer, this.business));
      this.status.set('saved');
    } catch (e) {
      this.status.set(e instanceof HttpErrorResponse && e.status === 409 ? 'changed' : { error: problemDetail(e) });
    }
  }

  /** The profile the client sent meanwhile, to review; the coach's own notes stay. */
  protected async showNew() {
    const mine = this.draft()?.reviewNotes ?? null;
    try {
      this.show(await this.service.profile(this.customer, this.business));
      this.draft.update(d => (d ? { ...d, reviewNotes: mine } : d));
      this.status.set('idle');
    } catch (e) {
      this.status.set({ error: problemDetail(e) });
    }
  }

  protected failure(): string | null {
    const s = this.status();
    return typeof s === 'object' ? s.error : null;
  }
}
