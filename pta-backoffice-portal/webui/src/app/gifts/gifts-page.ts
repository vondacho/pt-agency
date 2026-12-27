import { Component, computed, effect, ElementRef, inject, linkedSignal, resource, signal } from '@angular/core';
import { RouterLink } from '@angular/router';

import { moment, problemDetail } from '../api';
import { ArticlesService } from '../articles/articles.service';
import { AuthService } from '../auth/auth.service';
import { type Key, lang, LANG_NAMES, languages, t } from '../i18n/i18n';
import { SortHeader, Sorting } from '../sort';
import { Gift, GiftsService } from './gifts.service';

/** The longest message to go with a gift. */
export const LONGEST_MESSAGE = 300;

/** Passes and subscriptions the owner offers to an e-mail address, for free: a link that gives them, once. */
@Component({
  selector: 'pta-gifts-page',
  imports: [RouterLink, SortHeader],
  templateUrl: './gifts-page.html',
  styles: '[data-again] { margin-bottom: 1rem; }',
})
export class GiftsPage {
  private readonly service = inject(GiftsService);
  private readonly catalogue = inject(ArticlesService);
  protected readonly auth = inject(AuthService);

  private readonly host = inject<ElementRef<HTMLElement>>(ElementRef).nativeElement;

  protected readonly t = t;
  protected readonly moment = moment;
  protected readonly languages = languages;
  protected readonly langNames = LANG_NAMES;
  protected readonly longest = LONGEST_MESSAGE;

  protected readonly kinds: Record<Gift['giverKind'], Key> = {
    OWNER: 'invitations.owner', STAFF: 'invitations.staff', COACH: 'invitations.coach', CUSTOMER: 'invitations.client',
  };

  protected readonly gifts = resource({
    params: () => (this.auth.owner() ? {} : undefined),
    loader: () => this.service.list(),
  });
  protected readonly sorting = new Sorting<Gift>('gifts', {
    address: (g) => g.address ?? g.customer?.name, article: (g) => g.article, by: (g) => g.giver, day: (g) => g.createdAt, state: (g) => g.state,
  }, { column: 'day', direction: 'descending' });
  protected readonly rows = computed(() => this.sorting.sort(this.gifts.hasValue() ? this.gifts.value() : []));

  /** null: gifts are possible; undefined: not known yet */
  protected readonly obstacle = signal<'DEMO' | 'NO_SITE' | null | undefined>(undefined);
  /** the subscriptions and passes on sale to clients, but trials */
  protected readonly articles = signal<{ id: string; name: string }[] | null>(null);

  protected readonly article = signal('');
  protected readonly address = signal('');
  protected readonly message = signal('');
  /** the e-mail's: the site's, whenever that changes, until another is picked */
  protected readonly language = linkedSignal<string>(() => lang());
  /** the gift being sent again, and to which address */
  protected readonly again = signal<{ id: string; address: string } | null>(null);
  protected readonly resending = computed(() => this.rows().find((g) => g.id === this.again()?.id && g.state === 'SENT'));
  protected readonly busy = signal(false);
  protected readonly error = signal('');
  protected readonly done = signal('');

  constructor() {
    let asked = false;
    effect(() => {
      if (!this.auth.owner() || asked) return;
      asked = true;
      void this.run(async () => {
        const [obstacle, all] = await Promise.all([this.service.obstacle(), this.catalogue.list(null)]);
        this.articles.set(all
          .filter((a) => a.onSale && a.clients !== false && a.profile.some((p) => p === 'SUBSCRIPTION' || p === 'PASS')
            && !a.profile.includes('TRIAL') && !a.profile.includes('PROGRAM'))
          .map((a) => ({ id: a.id!, name: a.name })));
        this.obstacle.set(obstacle);
      });
    });
  }

  protected offer() {
    const address = this.address().trim();
    if (!address || !this.article()) return;
    return this.run(async () => {
      const gift = await this.service.offer({ address, language: this.language(), message: this.message().trim(), article: this.article() });
      this.address.set('');
      this.message.set('');
      this.done.set(t('gifts.sent', { address: gift.address ?? address }));
      this.gifts.reload();
    });
  }

  /** Its form opens above the list, and takes the focus. */
  protected startAgain(g: Gift) {
    this.again.set({ id: g.id, address: g.address ?? '' });
    setTimeout(() => this.host.querySelector<HTMLInputElement>('[name=newAddress]')?.focus());
  }

  protected sendAgain() {
    const { id, address } = this.again()!;
    if (!address.trim()) return;
    return this.run(async () => {
      const gift = await this.service.sendAgain(id, address.trim());
      this.again.set(null);
      this.done.set(t('gifts.sentAgain', { address: gift.address ?? address }));
      this.gifts.reload();
    });
  }

  protected cancel(g: Gift) {
    return this.run(async () => {
      await this.service.cancel(g.id);
      this.done.set(t('gifts.cancelled', { address: g.address ?? '' }));
      this.gifts.reload();
    });
  }

  private async run(action: () => Promise<void>) {
    this.busy.set(true);
    this.error.set('');
    this.done.set('');
    try {
      await action();
    } catch (e) {
      this.error.set(problemDetail(e));
    } finally {
      this.busy.set(false);
    }
  }
}
