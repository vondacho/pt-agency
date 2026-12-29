import { afterNextRender, Component, computed, ElementRef, inject, input, output, viewChild } from '@angular/core';

import { Key, lang, t } from '../i18n/i18n';
import { Exercise, inLang, langOf, Picture } from './library.service';

/** Another business's exercise, read in full and never changed: in the coach's language when it is written in it. */
@Component({
  selector: 'pta-exercise-reading',
  template: `
    @let x = exercise();
    <article class="panel exercise-reading">
      <h2 #title tabindex="-1" [attr.lang]="langOf(x.name, lang())">{{ inLang(x.name, lang()) }}</h2>
      <p class="badges">
        <span class="badge">{{ word('levels', x.level) }}</span>
        @if (x.owner) { <span class="badge is-ok">{{ t('marketplace.from', { name: x.ownerName || x.owner }) }}</span> }
        @if (x.licensed) { <span class="badge">{{ t('marketplace.bought') }}</span> }
      </p>
      @if (inLang(x.description, lang()); as description) { <p [attr.lang]="langOf(x.description, lang())">{{ description }}</p> }
      @if (steps().length) {
        <h3>{{ t('library.instructions') }}</h3>
        <ol [attr.lang]="langOf(x.instructions, lang())">
          @for (step of steps(); track $index) { <li>{{ step }}</li> }
        </ol>
      }
      @if (video(); as url) {
        <p><a class="button" data-video [href]="url" target="_blank" rel="noopener noreferrer">{{ t('library.watch') }}</a></p>
      }
      @if (x.pictures.length) {
        <ul class="picture-list">
          @for (p of x.pictures; track p.name) {
            <li><img [src]="pictureUrl()(x, p)" [alt]="t('library.pictureOf', { name: inLang(x.name, lang()) })" loading="lazy"></li>
          }
        </ul>
      }
      <dl>
        @for (tag of tags; track tag) {
          @if (x[tag].length) { <dt>{{ t($any('library.tag.' + tag)) }}</dt> <dd>{{ joined(tag, x[tag]) }}</dd> }
        }
      </dl>
      @if (x.contraindications.length) {
        <p class="contra"><span class="badge is-caution">{{ t('library.notFor') }}</span> {{ joined('contraindications', x.contraindications) }}</p>
      }
      <div class="actions">
        <ng-content />
        <button type="button" class="button" (click)="closed.emit()">{{ backTo() }}</button>
      </div>
    </article>
  `,
  styles: `
    h2 { margin-top: 0; }
    h2:focus { outline: none; }
    .badges { display: flex; flex-wrap: wrap; gap: 0.35rem; }
    ol { padding-inline-start: 1.4rem; }
    ol li + li { margin-top: 0.25rem; }
    dl { display: grid; grid-template-columns: max-content 1fr; gap: 0.25rem 1rem; }
    dt { color: var(--muted); }
    dd { margin: 0; }
  `,
})
export class ExerciseReading {
  readonly exercise = input.required<Exercise>();
  /** the address of one of its pictures */
  readonly pictureUrl = input.required<(exercise: Exercise, picture: Picture) => string>();
  /** where the button to close it leads */
  readonly backTo = input.required<string>();
  readonly closed = output<void>();

  protected readonly t = t;
  protected readonly lang = lang;
  protected readonly inLang = inLang;
  protected readonly langOf = langOf;
  protected readonly tags = ['muscles', 'patterns', 'equipment', 'goals'] as const;
  private readonly title = viewChild.required<ElementRef<HTMLElement>>('title');

  /** written one per line */
  protected readonly steps = computed(() => inLang(this.exercise().instructions, lang()).split('\n').map((s) => s.trim()).filter((s) => s));
  /** another business wrote the address: only one that opens a site safely */
  protected readonly video = computed(() => (this.exercise().videoUrl?.startsWith('https://') ? this.exercise().videoUrl : null));

  constructor() {
    // it takes the list's place: read from its top
    afterNextRender(() => this.title().nativeElement.focus());
  }

  protected word(group: string, value: string): string {
    return t(`library.${group}.${value}` as Key);
  }

  protected joined(group: string, values: string[]): string {
    return values.map((v) => this.word(group, v)).join(', ');
  }
}
