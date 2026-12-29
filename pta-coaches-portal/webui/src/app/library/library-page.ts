import { NgTemplateOutlet } from '@angular/common';
import { Component, computed, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';

import { problemDetail } from '../api';
import { Key, lang, t } from '../i18n/i18n';
import { ExerciseReading } from './exercise-reading';
import {
  Exercise, ExerciseInput, ExerciseLang, inLang, Level, LibraryService, pictureUrl, Search, Visibility, Vocabulary,
} from './library.service';

/** The accepted pictures: their types and size (pta-training's limits). */
export const PICTURE_TYPES = ['image/jpeg', 'image/png', 'image/webp'];
export const PICTURE_MAX = 5 * 1024 * 1024;
export const PICTURE_COUNT = 6;

type Tag = 'muscles' | 'patterns' | 'equipment' | 'goals' | 'contraindications';

/**
 * The business's exercise library: searched by words, level, the equipment there is, muscle, goal and who may use it;
 * each exercise written (in the languages the coach chooses), illustrated with pictures and its video linked.
 */
@Component({
  selector: 'pta-library-page',
  imports: [ExerciseReading, NgTemplateOutlet, RouterLink],
  templateUrl: './library-page.html',
})
export class LibraryPage {
  private readonly service = inject(LibraryService);

  protected readonly t = t;
  protected readonly lang = lang;
  protected readonly inLang = inLang;
  protected readonly pictureUrl = pictureUrl;
  protected readonly tags: Tag[] = ['muscles', 'patterns', 'equipment', 'goals', 'contraindications'];

  protected readonly vocabulary = signal<Vocabulary | null>(null);
  protected readonly exercises = signal<Exercise[] | null>(null);
  protected readonly search = signal<Search>({ q: '', level: '', equipment: [], muscle: '', goal: '', visibility: '' });
  /** Why the words exercises are described with, or the exercises, cannot be read: the rest of the page stays. */
  protected readonly wordsError = signal<string | null>(null);
  protected readonly listError = signal<string | null>(null);
  /** The searches made: only the last one's answer counts. */
  private searches = 0;

  /** Another business's exercise, read in full. */
  protected readonly reading = signal<Exercise | null>(null);

  /** The exercise being written: a new one (no id) or one of the library. */
  protected readonly editing = signal<(ExerciseInput & { id?: string; pictures?: Exercise['pictures'] }) | null>(null);
  /** The language the texts are written in, in the editor. */
  protected readonly writing = signal<ExerciseLang>('en');
  protected readonly error = signal<string | null>(null);
  protected readonly saving = signal(false);
  protected readonly saved = signal(false);
  /** Asked to remove the exercise: confirm it first. */
  protected readonly confirming = signal(false);

  protected readonly filtered = computed(() => {
    const s = this.search();
    return !!(s.q || s.level || s.muscle || s.goal || s.visibility || s.equipment?.length);
  });

  constructor() {
    this.loadWords();
    this.load();
  }

  private loadWords() {
    this.service.vocabulary()
      .then(v => {
        this.vocabulary.set(v);
        this.wordsError.set(null);
        const mine = lang() as ExerciseLang;
        if (v.languages.includes(mine)) this.writing.set(mine);
      })
      .catch(e => this.wordsError.set(problemDetail(e)));
  }

  protected load() {
    const search = ++this.searches;
    this.service.find(this.search())
      .then(list => {
        if (search !== this.searches) return;
        this.exercises.set(list);
        this.listError.set(null);
      })
      .catch(e => {
        if (search === this.searches) this.listError.set(problemDetail(e));
      });
  }

  protected tryAgain() {
    if (!this.vocabulary()) this.loadWords();
    if (this.listError()) this.load();
  }

  /** Stops using another business's exercise: it leaves the library, theirs stays. */
  protected async stopUsing(x: Exercise) {
    this.error.set(null);
    try {
      await this.service.remove(x.id);
      this.reading.set(null);
      this.load();
    } catch (e) {
      this.error.set(problemDetail(e));
    }
  }

  protected filter(changes: Partial<Search>) {
    this.search.update(s => ({ ...s, ...changes }));
    this.load();
  }

  protected toggleEquipment(item: string, on: boolean) {
    const current = this.search().equipment ?? [];
    this.filter({ equipment: on ? [...current, item] : current.filter(e => e !== item) });
  }

  protected clear() {
    this.search.set({ q: '', level: '', equipment: [], muscle: '', goal: '', visibility: '' });
    this.load();
  }

  /** Opens one: the library's own to change it, another business's to read it. */
  protected open(x: Exercise) {
    this.error.set(null);
    if (x.owner) this.reading.set(x);
    else this.edit(x);
  }

  // the words of the vocabulary, in the portal's language

  protected word(group: 'levels' | Tag | 'visibilities', value: string): string {
    return t(`library.${group}.${value}` as Key);
  }

  protected joined(group: Tag, values: string[]): string {
    return values.map(v => this.word(group, v)).join(', ');
  }

  // writing an exercise

  protected create() {
    this.edit({
      name: {}, description: {}, instructions: {}, videoUrl: null, level: 'BEGINNER', muscles: [], patterns: [],
      equipment: ['NONE'], goals: [], contraindications: [], visibility: 'PRIVATE',
    });
  }

  protected edit(exercise: ExerciseInput & { id?: string; pictures?: Exercise['pictures'] }) {
    this.editing.set(structuredClone(exercise));
    this.error.set(null);
    this.saved.set(false);
    this.confirming.set(false);
  }

  protected close() {
    this.editing.set(null);
    this.error.set(null);
  }

  private change(update: (e: NonNullable<ReturnType<typeof this.editing>>) => void) {
    const current = this.editing();
    if (!current) return;
    const next = structuredClone(current);
    update(next);
    this.editing.set(next);
    this.saved.set(false);
  }

  protected setText(field: 'name' | 'description' | 'instructions', value: string) {
    this.change(e => (e[field] = { ...e[field], [this.writing()]: value }));
  }

  protected set(changes: { videoUrl?: string; level?: Level; visibility?: Visibility }) {
    this.change(e => Object.assign(e, changes));
  }

  protected toggle(tag: Tag, value: string, on: boolean) {
    this.change(e => (e[tag] = on ? [...e[tag], value] : e[tag].filter(v => v !== value)));
  }

  /** The languages the exercise is written in (its name). */
  protected writtenIn(e: ExerciseInput): string[] {
    return Object.entries(e.name).filter(([, v]) => !!v).map(([l]) => l);
  }

  protected async save() {
    const e = this.editing();
    if (!e) return;
    if (!this.writtenIn(e).length) {
      this.error.set(t('library.nameRequired'));
      return;
    }
    this.saving.set(true);
    this.error.set(null);
    const input: ExerciseInput = {
      name: e.name, description: e.description, instructions: e.instructions,
      videoUrl: e.videoUrl?.trim() || null, level: e.level, muscles: e.muscles, patterns: e.patterns,
      equipment: e.equipment, goals: e.goals, contraindications: e.contraindications, visibility: e.visibility,
    };
    try {
      const saved = e.id ? await this.service.change(e.id, input) : await this.service.create(input);
      this.edit(saved);
      this.saved.set(true);
      this.load();
    } catch (failure) {
      this.error.set(problemDetail(failure));
    } finally {
      this.saving.set(false);
    }
  }

  protected async remove() {
    const e = this.editing();
    if (!e?.id) return;
    try {
      await this.service.remove(e.id);
      this.close();
      this.load();
    } catch (failure) {
      this.error.set(problemDetail(failure));
    }
  }

  // pictures

  protected async upload(input: HTMLInputElement) {
    const e = this.editing();
    const file = input.files?.[0];
    input.value = '';
    if (!e?.id || !file) return;
    if (!PICTURE_TYPES.includes(file.type)) return this.error.set(t('library.pictureType'));
    if (file.size > PICTURE_MAX) return this.error.set(t('library.pictureSize'));
    this.error.set(null);
    try {
      const picture = await this.service.addPicture(e.id, file);
      this.change(x => (x.pictures = [...(x.pictures ?? []), picture]));
      this.load();
    } catch (failure) {
      this.error.set(problemDetail(failure));
    }
  }

  protected async removePicture(name: string) {
    const e = this.editing();
    if (!e?.id) return;
    this.error.set(null);
    try {
      await this.service.removePicture(e.id, name);
      this.change(x => (x.pictures = (x.pictures ?? []).filter(p => p.name !== name)));
      this.load();
    } catch (failure) {
      this.error.set(problemDetail(failure));
    }
  }

  protected readonly pictureCount = PICTURE_COUNT;
}
