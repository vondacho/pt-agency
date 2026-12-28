import { Component, computed, effect, inject, input, signal, untracked } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';

import { problemDetail, today } from '../api';
import { AuthService } from '../auth/auth.service';
import { defaultLanguage, lang, LANG_NAMES, languages, t } from '../i18n/i18n';
import { ArticleContents } from './article-contents';
import { Article, ArticlesService, Content, PackChoice, Template, Translation } from './articles.service';
import {
  ArticleType, countsSessions, DURATIONS, isAccess, isSession, opens, read, tagLabel, themesFor, themeTag, toggleGrant, typeHint, typeLabel, TYPES, write,
} from './badges';

/**
 * An article to create or change: name, description, days on sale, price, an optional quota of sessions, what it is
 * (its type, its validity, its themes: see badges.ts), what a subscription or pass gives access to, and the course
 * details of a session article. It shows which passes open a session, and which sessions a pass opens.
 */
@Component({
  selector: 'pta-article-form-page',
  imports: [ArticleContents, ReactiveFormsModule, RouterLink],
  templateUrl: './article-form-page.html',
})
export class ArticleFormPage {
  private readonly service = inject(ArticlesService);
  private readonly router = inject(Router);
  private readonly fb = inject(FormBuilder).nonNullable;

  /** The article's id from the route; undefined for a new article. */
  readonly id = input<string>();

  protected readonly auth = inject(AuthService);
  protected readonly t = t;
  /** the business's currency, for the price */
  protected readonly currency = inject(AuthService).currency;
  protected readonly loading = signal(false);
  protected readonly busy = signal(false);
  protected readonly error = signal('');
  protected readonly saved = signal('');
  protected readonly onSale = signal<boolean | null>(null);
  /** on sale, or to be: there is something to close */
  protected readonly closable = signal(true);
  protected readonly isNew = computed(() => !this.id());

  protected readonly form = this.fb.group({
    name: ['', Validators.required],
    description: ['', Validators.required],
    validFrom: [today(), Validators.required],
    validTo: [''],
    price: [0, [Validators.required, Validators.min(0)]],
    quotaMin: [null as number | null],
    quotaMax: [null as number | null],
    level: [''],
    prerequisites: [''],
    whatToBring: [''],
    cancellationHours: [null as number | null],
    /** one per line */
    objectives: [''],
    program: [''],
    pack: [''],
  });

  protected readonly types = TYPES;
  protected readonly durations = DURATIONS;
  protected readonly typeLabel = typeLabel;
  protected readonly typeHint = typeHint;
  protected readonly tagLabel = tagLabel;

  protected readonly langNames: Record<string, string> = LANG_NAMES;
  /** by language; those in a language no longer offered are kept */
  protected readonly translations = signal<Record<string, Translation>>({});
  /** The business's languages but its default one, which the article's own name is in; and any already translated. */
  protected readonly otherLanguages = computed(() =>
    languages().filter(l => l !== defaultLanguage() || this.translations()[l]));

  /** the language whose words are edited; empty: the article's own */
  protected readonly language = signal('');
  /** The article's own words are in the default language, unless translated in it: then they are in another one. */
  protected readonly mainName = computed(() =>
    this.translations()[defaultLanguage()] ? t('article.mainWording') : LANG_NAMES[defaultLanguage()]);

  /** what the article is; null until chosen, for a new article */
  protected readonly type = signal<ArticleType | null>(null);
  protected readonly duration = signal('');
  protected readonly trial = signal(false);
  protected readonly themes = signal<string[]>([]);
  protected readonly grants = signal<string[]>([]);
  protected readonly themeError = signal('');

  protected readonly isSession = computed(() => isSession(this.type()));
  protected readonly isAccess = computed(() => isAccess(this.type()));
  /** a programme (PROGRAM): sells one of the business's templates */
  protected readonly isProgram = computed(() => this.type() === 'PROGRAM');
  protected readonly templates = signal<Template[] | null>(null);
  /** a pack of exercises (EXERCISES): sells one of the business's packs */
  protected readonly isPack = computed(() => this.type() === 'EXERCISES');
  protected readonly packs = signal<PackChoice[] | null>(null);
  /** a digital product (DIGITAL): files and links, added once it is saved */
  protected readonly isDigital = computed(() => this.type() === 'DIGITAL');
  protected readonly contents = signal<Content[]>([]);
  protected readonly countsSessions = computed(() => countsSessions(this.type()));
  /** a physical product: paid online, collected at the studio */
  protected readonly isProduct = computed(() => this.type() === 'PRODUCT');
  protected readonly soldOut = signal(false);

  /** The business's articles: their themes to choose from, and what opens what; null when they cannot be read. */
  private readonly articles = signal<Article[] | null>(null);
  protected readonly themeOptions = computed(() => themesFor(this.type(), this.articles() ?? [], this.themes()));
  protected readonly grantOptions = computed(() => [
    'COURSE', 'PERSONAL_TRAINING', ...themesFor(this.type(), this.articles() ?? [], this.grants())
      .filter(tag => tag !== 'SESSION' && tag !== 'COURSE' && tag !== 'PERSONAL_TRAINING'),
  ]);
  private readonly profile = computed(() => {
    const type = this.type();
    return type ? write({ type, duration: this.duration(), trial: this.trial(), themes: this.themes() }) : [];
  });
  /** The subscriptions and passes opening this session, or the sessions this one opens; null: neither, or unknown. */
  protected readonly matches = computed(() => {
    const others = this.articles()?.filter(a => a.id !== this.id());
    if (!others || !(this.isSession() || this.isAccess())) return null;
    const self = { profile: this.profile(), grants: this.grants() };
    return this.isAccess()
      ? others.filter(a => isSession(read(a.profile).type) && opens(self, a))
      : others.filter(a => isAccess(read(a.profile).type) && opens(a, self));
  });

  constructor() {
    this.service.list(null).then(list => this.articles.set(list), () => this.articles.set(null));
    effect(() => {
      if (this.isProgram() && untracked(this.templates) === null) {
        this.templates.set([]);
        this.service.templates().then(list => this.templates.set(list)).catch(e => this.error.set(problemDetail(e)));
      }
    });
    effect(() => {
      if (this.isPack() && untracked(this.packs) === null) {
        this.packs.set([]);
        this.service.packs().then(list => this.packs.set(list)).catch(e => this.error.set(problemDetail(e)));
      }
    });
    effect(() => {
      const id = this.id();
      if (id) void this.load(id);
    });
  }

  protected packTitle(pack: PackChoice): string {
    return pack.title[lang()] ?? pack.title[defaultLanguage()] ?? Object.values(pack.title)[0] ?? '';
  }

  protected choose(type: ArticleType) {
    this.type.set(type);
  }

  protected toggleTheme(tag: string) {
    this.themes.update(themes => themes.includes(tag) ? themes.filter(theme => theme !== tag) : [...themes, tag]);
  }

  protected addTheme(input: HTMLInputElement) {
    if (!input.value.trim()) return;
    const tag = themeTag(input.value);
    this.themeError.set(tag ? '' : t('article.themeReserved', { name: input.value.trim() }));
    if (!tag) return;
    if (!this.themes().includes(tag)) this.toggleTheme(tag);
    input.value = '';
  }

  protected translate(language: string, field: keyof Translation, text: string) {
    // one objective per line
    const value = field === 'objectives' ? text.split('\n') : text;
    this.translations.update(all => ({ ...all, [language]: { ...all[language], [field]: value } }));
  }

  protected translated(language: string): boolean {
    const words = this.translations()[language];
    return [words?.name, words?.description, ...(this.isSession() ? [words?.level, words?.prerequisites, words?.whatToBring, ...(words?.objectives ?? [])] : [])].some(w => w?.trim());
  }

  protected toggleGrant(tag: string) {
    this.grants.update(grants => toggleGrant(grants, tag));
  }

  /** What a pass opens, in the plural for the kinds of sessions. */
  protected grantLabel(tag: string): string {
    return tag === 'COURSE' ? t('article.groupClasses') : tag === 'PERSONAL_TRAINING' ? t('article.personalSessions') : tagLabel(tag);
  }

  private async load(id: string) {
    this.loading.set(true);
    this.error.set('');
    try {
      const a = await this.service.get(id);
      this.form.patchValue({
        name: a.name, description: a.description, validFrom: a.validFrom, validTo: a.validTo ?? '', price: a.price,
        quotaMin: a.quotaMin ?? null, quotaMax: a.quotaMax ?? null,
        objectives: (a.course?.objectives ?? []).join('\n'), level: a.course?.level ?? '', prerequisites: a.course?.prerequisites ?? '', whatToBring: a.course?.whatToBring ?? '',
        cancellationHours: a.course?.cancellationHours ?? null, program: a.program ?? '', pack: a.pack ?? '',
      });
      this.translations.set(a.translations ?? {});
      const badges = read(a.profile);
      this.type.set(badges.type);
      this.duration.set(badges.duration);
      this.trial.set(badges.trial);
      this.themes.set(badges.themes);
      this.grants.set(a.grants ?? []);
      this.soldOut.set(a.soldOut ?? false);
      this.contents.set(a.contents ?? []);
      this.showSale(a);
    } catch (e) {
      this.error.set(problemDetail(e));
    } finally {
      this.loading.set(false);
    }
  }

  private showSale(a: Article) {
    this.onSale.set(a.onSale ?? null);
    this.closable.set(a.onSale !== false || a.validFrom > today());
  }

  protected async save() {
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      // the words missing are the article's own
      if (this.form.controls.name.invalid || this.form.controls.description.invalid) this.language.set('');
      this.error.set(t('article.required'));
      return;
    }
    if (!this.type()) {
      this.error.set(t('article.chooseType'));
      return;
    }
    const v = this.form.getRawValue();
    const objectives = v.objectives.split('\n').map(o => o.trim()).filter(o => o);
    if (this.isProgram() && !v.program) {
      this.error.set(t('article.chooseTemplate'));
      return;
    }
    if (this.isPack() && !v.pack) {
      this.error.set(t('article.choosePack'));
      return;
    }
    const article: Article = {
      id: this.id(), name: v.name, description: v.description, validFrom: v.validFrom, validTo: v.validTo || null,
      price: Number(v.price), profile: this.profile(), grants: this.isAccess() ? this.grants() : [], 
      quotaMin: this.countsSessions() ? v.quotaMin : null, quotaMax: this.countsSessions() ? v.quotaMax : null,
      course: this.isSession() ? {
        objectives, level: v.level || null, prerequisites: v.prerequisites || null, whatToBring: v.whatToBring || null,
        cancellationHours: v.cancellationHours,
      } : null,
      program: this.isProgram() ? v.program : null,
      pack: this.isPack() ? v.pack : null,
      soldOut: this.isProduct() && this.soldOut(),
      // only a session has course details
      translations: this.isSession() ? this.translations() : Object.fromEntries(Object.entries(this.translations())
        .map(([language, words]) => [language, { name: words.name, description: words.description }])),
    };
    await this.run(async () => {
      const result = await this.service.save(article);
      this.saved.set(t('article.saved', { name: result.name }));
      if (!article.id) await this.router.navigate(['/articles', result.id]);
      else this.showSale(result);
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
