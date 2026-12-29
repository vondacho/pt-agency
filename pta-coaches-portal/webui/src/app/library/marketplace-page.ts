import { NgTemplateOutlet } from '@angular/common';
import { HttpErrorResponse } from '@angular/common/http';
import { Component, computed, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';

import { problemDetail } from '../api';
import { Key, lang, t } from '../i18n/i18n';
import { ExerciseReading } from './exercise-reading';
import { inLang, LibraryService, Offer, Search, sharedPictureUrl, Vocabulary } from './library.service';

/**
 * The marketplace: the exercises other businesses share, searched like the library. Each is used as it is (it stays
 * theirs, their changes reach it) or copied as the business's own, to change it.
 */
@Component({
  selector: 'pta-marketplace-page',
  imports: [ExerciseReading, NgTemplateOutlet, RouterLink],
  templateUrl: './marketplace-page.html',
})
export class MarketplacePage {
  private readonly service = inject(LibraryService);
  protected readonly t = t;
  protected readonly lang = lang;
  protected readonly inLang = inLang;
  protected readonly pictureUrl = sharedPictureUrl;

  protected readonly vocabulary = signal<Vocabulary | null>(null);
  protected readonly offers = signal<Offer[] | null>(null);
  protected readonly search = signal<Search>({ q: '', level: '', muscle: '', goal: '' });
  /** Why the words exercises are described with, or the offers, cannot be read. */
  protected readonly wordsError = signal<string | null>(null);
  protected readonly listError = signal<string | null>(null);
  /** The searches made: only the last one's answer counts. */
  private searches = 0;
  /** The offer read in full, as the list last told it: none once it is no longer shared. */
  protected readonly readingId = signal<string | null>(null);
  protected readonly reading = computed(() => this.offers()?.find(o => o.id === this.readingId()));
  protected readonly error = signal<string | null>(null);
  /** What was just done, said once. */
  protected readonly done = signal<string | null>(null);
  protected readonly busy = signal<string | null>(null);
  protected readonly filtered = computed(() => {
    const s = this.search();
    return !!(s.q || s.level || s.muscle || s.goal);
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
      })
      .catch(e => this.wordsError.set(problemDetail(e)));
  }

  protected load() {
    const search = ++this.searches;
    this.service.marketplace(this.search())
      .then(list => {
        if (search !== this.searches) return;
        this.offers.set(list);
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

  protected open(id: string | null) {
    this.error.set(null);
    this.done.set(null);
    this.readingId.set(id);
  }

  protected filter(changes: Partial<Search>) {
    this.search.update(s => ({ ...s, ...changes }));
    this.load();
  }

  protected word(group: string, value: string): string {
    return t(`library.${group}.${value}` as Key);
  }

  protected async use(o: Offer) {
    await this.act(o, () => this.service.use(o.id), 'marketplace.usedDone');
  }

  protected async copy(o: Offer) {
    await this.act(o, () => this.service.copy(o.id), 'marketplace.copiedDone');
  }

  private async act(o: Offer, call: () => Promise<unknown>, said: Key) {
    this.busy.set(o.id);
    this.error.set(null);
    this.done.set(null);
    try {
      await call();
      this.done.set(t(said, { name: inLang(o.name, lang()) }));
      this.load();
    } catch (e) {
      this.error.set(problemDetail(e));
      // no longer shared: it leaves the list
      if (e instanceof HttpErrorResponse && e.status === 404) this.load();
    } finally {
      this.busy.set(null);
    }
  }
}
