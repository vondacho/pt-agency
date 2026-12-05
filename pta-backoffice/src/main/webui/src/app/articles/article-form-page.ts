import { Component, computed, effect, inject, input, signal } from '@angular/core';
import { FormArray, FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';

import { problemDetail, today } from '../api';
import { AuthService } from '../auth/auth.service';
import { t } from '../i18n/i18n';
import { Article, ArticlesService, Template } from './articles.service';

/**
 * An article to create or change: name, description, days on sale, price, what it is (profile tags) and what it gives
 * access to (grant tags), an optional quota of sessions, and the course details of a session article.
 */
@Component({
  selector: 'pta-article-form-page',
  imports: [ReactiveFormsModule, RouterLink],
  templateUrl: './article-form-page.html',
})
export class ArticleFormPage {
  private readonly service = inject(ArticlesService);
  private readonly router = inject(Router);
  private readonly fb = inject(FormBuilder).nonNullable;

  /** The article's id from the route; undefined for a new article. */
  readonly id = input<string>();

  protected readonly tags = this.service.tags;
  protected readonly t = t;
  /** the business's currency, for the price */
  protected readonly currency = inject(AuthService).currency;
  protected readonly loading = signal(false);
  protected readonly busy = signal(false);
  protected readonly error = signal('');
  protected readonly saved = signal('');
  protected readonly onSale = signal<boolean | null>(null);
  protected readonly isNew = computed(() => !this.id());

  protected readonly form = this.fb.group({
    name: ['', Validators.required],
    description: ['', Validators.required],
    validFrom: [today(), Validators.required],
    validTo: [''],
    price: [0, [Validators.required, Validators.min(0)]],
    profile: [[] as string[]],
    grants: [[] as string[]],
    quotaMin: [null as number | null],
    quotaMax: [null as number | null],
    level: [''],
    prerequisites: [''],
    whatToBring: [''],
    cancellationHours: [null as number | null],
    objectives: this.fb.array<string>([]),
    program: [''],
  });

  protected get objectives(): FormArray {
    return this.form.controls.objectives;
  }

  protected readonly isSession = signal(false);
  /** a programme (PROGRAM): sells one of the business's templates */
  protected readonly isProgram = signal(false);
  protected readonly templates = signal<Template[] | null>(null);

  constructor() {
    this.form.controls.profile.valueChanges.subscribe(profile => {
      this.isSession.set(profile.includes('SESSION'));
      this.isProgram.set(profile.includes('PROGRAM'));
      if (this.isProgram() && this.templates() === null) {
        this.templates.set([]);
        this.service.templates().then(list => this.templates.set(list)).catch(e => this.error.set(problemDetail(e)));
      }
    });
    effect(() => {
      const id = this.id();
      if (id) void this.load(id);
    });
  }

  protected hasTag(control: 'profile' | 'grants', tag: string): boolean {
    return this.form.controls[control].value.includes(tag);
  }

  protected toggleTag(control: 'profile' | 'grants', tag: string) {
    const current = this.form.controls[control].value;
    this.form.controls[control].setValue(current.includes(tag) ? current.filter(t => t !== tag) : [...current, tag]);
  }

  protected addObjective(text = '') {
    this.objectives.push(this.fb.control(text));
  }

  protected removeObjective(index: number) {
    this.objectives.removeAt(index);
  }

  private async load(id: string) {
    this.loading.set(true);
    this.error.set('');
    try {
      const a = await this.service.get(id);
      this.objectives.clear();
      (a.course?.objectives ?? []).forEach(o => this.addObjective(o));
      this.form.patchValue({
        name: a.name, description: a.description, validFrom: a.validFrom, validTo: a.validTo ?? '', price: a.price,
        profile: a.profile ?? [], grants: a.grants ?? [], quotaMin: a.quotaMin ?? null, quotaMax: a.quotaMax ?? null,
        level: a.course?.level ?? '', prerequisites: a.course?.prerequisites ?? '', whatToBring: a.course?.whatToBring ?? '',
        cancellationHours: a.course?.cancellationHours ?? null, program: a.program ?? '',
      });
      this.onSale.set(a.onSale ?? null);
    } catch (e) {
      this.error.set(problemDetail(e));
    } finally {
      this.loading.set(false);
    }
  }

  protected async save() {
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      this.error.set(t('article.required'));
      return;
    }
    const v = this.form.getRawValue();
    const objectives = v.objectives.map(o => o.trim()).filter(o => o);
    if (this.isProgram() && !v.program) {
      this.error.set(t('article.chooseTemplate'));
      return;
    }
    const article: Article = {
      id: this.id(), name: v.name, description: v.description, validFrom: v.validFrom, validTo: v.validTo || null,
      price: Number(v.price), profile: v.profile, grants: v.grants, quotaMin: v.quotaMin, quotaMax: v.quotaMax,
      course: this.isSession() ? {
        objectives, level: v.level || null, prerequisites: v.prerequisites || null, whatToBring: v.whatToBring || null,
        cancellationHours: v.cancellationHours,
      } : null,
      program: this.isProgram() ? v.program : null,
    };
    await this.run(async () => {
      const result = await this.service.save(article);
      this.saved.set(t('article.saved', { name: result.name }));
      if (!article.id) await this.router.navigate(['/articles', result.id]);
      else this.onSale.set(result.onSale ?? null);
    });
  }

  protected async close() {
    if (!confirm(t('article.confirmClose'))) return;
    await this.run(async () => {
      await this.service.remove(this.id()!, false);
      await this.router.navigate(['/articles']);
    });
  }

  protected async remove() {
    if (!confirm(t('article.confirmRemove'))) return;
    await this.run(async () => {
      await this.service.remove(this.id()!, true);
      await this.router.navigate(['/articles']);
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
