import { Component, computed, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';

import { problemDetail } from '../api';
import { Key, lang, t } from '../i18n/i18n';
import { inLang, LibraryService, Offer, Search, sharedPictureUrl, Vocabulary } from './library.service';

/**
 * The marketplace: the exercises other businesses share, searched like the library. Each is used as it is (it stays
 * theirs, their changes reach it) or copied as the business's own, to change it.
 */
@Component({
  selector: 'pta-marketplace-page',
  imports: [RouterLink],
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
  protected readonly error = signal<string | null>(null);
  /** What was just done, said once. */
  protected readonly done = signal<string | null>(null);
  protected readonly busy = signal<string | null>(null);
  protected readonly filtered = computed(() => {
    const s = this.search();
    return !!(s.q || s.level || s.muscle || s.goal);
  });

  constructor() {
    this.service.vocabulary().then(v => this.vocabulary.set(v)).catch(() => undefined);
    this.load();
  }

  protected load() {
    this.service.marketplace(this.search())
      .then(list => this.offers.set(list))
      .catch(e => this.error.set(problemDetail(e)));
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
    } finally {
      this.busy.set(null);
    }
  }
}
