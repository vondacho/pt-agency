import { Component, computed, inject, signal } from '@angular/core';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';

import { problemDetail } from '../api';
import { Key, lang, t } from '../i18n/i18n';
import { Exercise, inLang, LibraryService } from '../library/library.service';
import { Fitting, ProfilesService } from '../profiles/profiles.service';
import { Block, ProgramInput, ProgramsService, ProgramStatus } from './programs.service';

/** A choice of the picker: an exercise, how it fits the client (when the programme is a client's). */
interface Choice {
  exercise: Exercise;
  fit?: Fitting;
}

/**
 * The programme builder: its title, weeks and notes; its sessions, each a list of exercises of the library with what
 * to do (sets of reps or seconds, load, tempo, rest). For a client, the library is matched against their profile:
 * suitable exercises first, the others flagged. Assigned, the client sees it on the site.
 */
@Component({
  selector: 'pta-program-page',
  imports: [RouterLink],
  templateUrl: './program-page.html',
})
export class ProgramPage {
  private readonly service = inject(ProgramsService);
  private readonly library = inject(LibraryService);
  private readonly profiles = inject(ProfilesService);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  protected readonly t = t;
  protected readonly lang = lang;
  protected readonly inLang = inLang;

  /** none: a new one */
  protected readonly id = signal<string | null>(null);
  protected readonly draft = signal<ProgramInput | null>(null);
  protected readonly clientName = signal<string | null>(null);
  protected readonly choices = signal<Choice[]>([]);
  /** Why the exercises are not checked against the client's profile: to be told, it is about their health. */
  protected readonly unchecked = signal<'unreadable' | 'none' | null>(null);
  protected readonly loadError = signal<string | null>(null);
  protected readonly error = signal<string | null>(null);
  protected readonly saved = signal(false);
  protected readonly saving = signal(false);
  protected readonly confirmingRemove = signal(false);
  /** The session whose picker is open, and its search. */
  protected readonly picking = signal<number | null>(null);
  protected readonly query = signal('');

  protected readonly byId = computed(() => new Map(this.choices().map(c => [c.exercise.id, c])));
  protected readonly shown = computed(() => {
    const q = this.query().trim().toLowerCase();
    return this.choices().filter(c => !q || Object.values(c.exercise.name).some(n => n?.toLowerCase().includes(q)));
  });

  constructor() {
    const id = this.route.snapshot.paramMap.get('id');
    const customer = this.route.snapshot.queryParamMap.get('customer');
    if (id && id !== 'new') {
      this.id.set(id);
      this.service.get(id)
        .then(view => this.open(view.program, view.program.customer ?? null))
        .catch(e => this.loadError.set(problemDetail(e)));
    } else {
      this.open({ customer, title: '', notes: null, weeks: 4, start: null, status: 'DRAFT', sessions: [{ name: 'A', blocks: [] }] }, customer);
    }
  }

  private open(program: ProgramInput, customer: string | null) {
    this.draft.set(structuredClone({ customer: program.customer ?? null, title: program.title, notes: program.notes ?? null,
      weeks: program.weeks, start: program.start ?? null, status: program.status, sessions: program.sessions }));
    if (customer) this.match(customer);
    else this.plainLibrary();
  }

  /** The library as it fits the client: suitable first. Asked again, what the coach wrote stays. */
  protected async match(customer: string) {
    try {
      const p = await this.profiles.profile(customer);
      this.clientName.set(p.former ? t('agenda.former') : p.name ?? null);
      this.unchecked.set(p.anamnesis ? null : 'none');
      if (p.fittings.length) return this.choices.set(p.fittings.map(f => ({ exercise: f.exercise, fit: f })));
    } catch {
      this.unchecked.set('unreadable');
    }
    if (!this.choices().length) await this.plainLibrary();
  }

  private plainLibrary() {
    return this.library.find({}).then(list => this.choices.set(list.map(exercise => ({ exercise }))))
      .catch(e => this.loadError.set(problemDetail(e)));
  }

  // what the coach writes

  private change(update: (p: ProgramInput) => void) {
    const current = this.draft();
    if (!current) return;
    const next = structuredClone(current);
    update(next);
    this.draft.set(next);
    this.saved.set(false);
  }

  protected set(changes: Partial<ProgramInput>) {
    this.change(p => Object.assign(p, changes));
  }

  protected text(value: string): string | null {
    return value.trim() ? value : null;
  }

  protected number(value: string): number | null {
    return value === '' ? null : Number(value);
  }

  protected addSession() {
    this.change(p => p.sessions.push({ name: String.fromCharCode(65 + p.sessions.length), blocks: [] }));
  }

  protected removeSession(i: number) {
    this.change(p => p.sessions.splice(i, 1));
  }

  protected setSession(i: number, changes: { name?: string; notes?: string | null }) {
    this.change(p => Object.assign(p.sessions[i], changes));
  }

  protected pick(session: number, exercise: Exercise) {
    const timed = exercise.patterns?.includes('ISOMETRIC') || exercise.patterns?.includes('DANCE');
    this.change(p => p.sessions[session].blocks.push(timed
      ? { exercise: exercise.id, sets: 3, seconds: 30, restSeconds: 60 }
      : { exercise: exercise.id, sets: 3, reps: 10, restSeconds: 60 }));
    this.picking.set(null);
    this.query.set('');
  }

  protected setBlock(session: number, block: number, changes: Partial<Block>) {
    this.change(p => Object.assign(p.sessions[session].blocks[block], changes));
  }

  /** Reps or seconds: switching keeps a sensible value. */
  protected measure(session: number, block: number, by: 'reps' | 'seconds') {
    this.change(p => {
      const b = p.sessions[session].blocks[block];
      if (by === 'reps') { b.reps = b.reps ?? 10; b.seconds = null; } else { b.seconds = b.seconds ?? 30; b.reps = null; }
    });
  }

  protected move(session: number, block: number, by: -1 | 1) {
    this.change(p => {
      const blocks = p.sessions[session].blocks;
      const to = block + by;
      if (to < 0 || to >= blocks.length) return;
      [blocks[block], blocks[to]] = [blocks[to], blocks[block]];
    });
  }

  protected removeBlock(session: number, block: number) {
    this.change(p => p.sessions[session].blocks.splice(block, 1));
  }

  protected name(exercise: string): string {
    const e = this.byId().get(exercise)?.exercise;
    return e ? inLang(e.name, lang()) : t('programs.removedExercise');
  }

  protected flags(exercise: string): string {
    return (this.byId().get(exercise)?.fit?.flags ?? []).map(f => t(`library.contraindications.${f}` as Key)).join(', ');
  }

  /** Why an exercise does not suit the client: their conditions, their level, their equipment. */
  protected why(c: Choice): string {
    if (!c.fit || c.fit.suitable) return '';
    const reasons = c.fit.flags.map(f => t(`library.contraindications.${f}` as Key));
    if (!c.fit.levelOk) reasons.push(t('programs.aboveLevel'));
    if (!c.fit.equipmentOk) reasons.push(t('programs.otherEquipment'));
    return reasons.join(', ');
  }

  // saving

  protected async save(status?: ProgramStatus) {
    const d = this.draft();
    if (!d) return;
    if (!d.title.trim()) return this.error.set(t('programs.titleRequired'));
    const program = { ...d, status: status ?? d.status };
    this.saving.set(true);
    this.error.set(null);
    try {
      const id = this.id();
      const saved = id ? await this.service.save(id, program) : await this.service.create(program);
      if (!id) {
        this.id.set(saved.id);
        // the same page, at its address: not a reason to fail the save
        this.router.navigate(['/programs', saved.id], { replaceUrl: true }).catch(() => undefined);
      }
      this.set({ status: saved.status });
      this.saved.set(true);
    } catch (e) {
      this.error.set(problemDetail(e));
    } finally {
      this.saving.set(false);
    }
  }

  protected async remove() {
    const id = this.id();
    const customer = this.draft()?.customer;
    if (!id) return;
    try {
      await this.service.remove(id);
      await this.router.navigate(customer ? ['/profiles', customer] : ['/programs']);
    } catch (e) {
      this.error.set(problemDetail(e));
    }
  }

  protected statusName(status: ProgramStatus): string {
    return t(`programs.status.${status}` as Key);
  }
}
