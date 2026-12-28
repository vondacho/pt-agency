import { Component, computed, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';

import { AuthService } from '../auth/auth.service';
import { Key, locale, t } from '../i18n/i18n';
import { problemDetail } from '../sessions/booking-actions.service';
import { ThemeService } from '../theme/theme.service';
import { Level, TrainingAnswers, TrainingProfile, TrainingProfileService, TrainingVocabulary } from './training-profile.service';

type Status = { kind: 'idle' } | { kind: 'saving' } | { kind: 'saved' } | { kind: 'error'; message: string };
type Group = 'goals' | 'equipment' | 'conditions';

/** How often one can train, as pta-training accepts it. */
const WEEKLY = { min: 1, max: 14 };
const MINUTES = [30, 45, 60, 75, 90, 120];

const EMPTY: TrainingAnswers = {
  goals: [], level: 'BEGINNER', sessionsPerWeek: 2, minutesPerSession: 60, equipment: [], conditions: [],
  injuries: null, screening: {}, medications: null, notes: null,
};

/**
 * The participant's training profile in this business (their anamnesis): their goals, how much they train and with
 * what, what to take care of, a health screening — and their consent to the processing of these health data. Their
 * coach reviews it and builds their programme on it. They may change it, or erase it.
 */
@Component({
  selector: 'pta-training-profile-page',
  imports: [RouterLink],
  templateUrl: './training-profile-page.html',
  styleUrl: './training-profile-page.scss',
})
export class TrainingProfilePage {
  private readonly service = inject(TrainingProfileService);
  protected readonly t = t;
  protected readonly themes = inject(ThemeService);
  protected readonly me = inject(AuthService).me;
  protected readonly loaded = inject(AuthService).loaded;

  protected readonly vocabulary = signal<TrainingVocabulary | null>(null);
  /** Theirs as kept; null: none yet; undefined: loading. */
  protected readonly profile = signal<TrainingProfile | null | undefined>(undefined);
  protected readonly answers = signal<TrainingAnswers>(structuredClone(EMPTY));
  protected readonly consent = signal(false);
  protected readonly status = signal<Status>({ kind: 'idle' });
  protected readonly loadError = signal<string | null>(null);
  protected readonly confirmingErase = signal(false);

  /** The consent is asked for the first time only. */
  protected readonly consentNeeded = computed(() => !this.profile());
  /** Every health question answered. */
  protected readonly screened = computed(() =>
    (this.vocabulary()?.questions ?? []).every(q => typeof this.answers().screening[q] === 'boolean'));
  protected readonly anyYes = computed(() => Object.values(this.answers().screening).some(v => v));
  protected readonly weekly = WEEKLY;
  /** the lengths to choose from, with the one kept: their coach may set any */
  protected readonly minutes = computed(() => {
    const kept = this.profile()?.minutesPerSession;
    return kept == null || MINUTES.includes(kept) ? MINUTES : [...MINUTES, kept].sort((a, b) => a - b);
  });

  constructor() {
    this.load();
  }

  private load() {
    this.loadError.set(null);
    Promise.all([this.service.vocabulary(), this.service.get()])
      .then(([vocabulary, profile]) => {
        this.vocabulary.set(vocabulary);
        this.show(profile);
      })
      .catch(e => this.loadError.set(problemDetail(e)));
  }

  private show(profile: TrainingProfile | null) {
    this.profile.set(profile);
    this.answers.set(profile ? {
      goals: profile.goals, level: profile.level, sessionsPerWeek: profile.sessionsPerWeek ?? null,
      minutesPerSession: profile.minutesPerSession ?? null, equipment: profile.equipment.filter(e => e !== 'NONE'),
      conditions: profile.conditions, injuries: profile.injuries ?? null, screening: { ...profile.screening },
      medications: profile.medications ?? null, notes: profile.notes ?? null,
    } : structuredClone(EMPTY));
    this.consent.set(false);
  }

  protected retry() {
    this.load();
  }

  protected word(group: 'levels' | 'goals' | 'equipment' | 'conditions' | 'questions', value: string): string {
    return t(`training.${group}.${value}` as Key);
  }

  protected set(changes: Partial<TrainingAnswers>) {
    this.answers.update(a => ({ ...a, ...changes }));
    this.status.set({ kind: 'idle' });
  }

  protected toggle(group: Group, value: string, on: boolean) {
    const current = this.answers()[group];
    this.set({ [group]: on ? [...current, value] : current.filter(v => v !== value) } as Partial<TrainingAnswers>);
  }

  protected answer(question: string, yes: boolean) {
    this.set({ screening: { ...this.answers().screening, [question]: yes } });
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

  protected async save() {
    if (!this.screened()) return this.status.set({ kind: 'error', message: t('training.answerAll') });
    if (this.consentNeeded() && !this.consent()) return this.status.set({ kind: 'error', message: t('training.consentRequired') });
    const weekly = this.answers().sessionsPerWeek;
    if (weekly != null && !(Number.isInteger(weekly) && weekly >= WEEKLY.min && weekly <= WEEKLY.max)) {
      return this.status.set({ kind: 'error', message: t('training.weeklyLimits', WEEKLY) });
    }
    this.status.set({ kind: 'saving' });
    try {
      this.show(await this.service.submit(this.answers(), this.consent()));
      this.status.set({ kind: 'saved' });
    } catch (e) {
      this.status.set({ kind: 'error', message: problemDetail(e) });
    }
  }

  protected async erase() {
    try {
      await this.service.erase();
      this.confirmingErase.set(false);
      this.show(null);
      this.status.set({ kind: 'idle' });
    } catch (e) {
      this.status.set({ kind: 'error', message: problemDetail(e) });
    }
  }

  protected date(iso: string | null | undefined): string {
    return iso ? new Date(iso).toLocaleDateString(locale(), { day: 'numeric', month: 'long', year: 'numeric' }) : '';
  }
}
