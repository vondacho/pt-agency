import { Component, computed, effect, inject, resource, signal } from '@angular/core';
import { RouterLink } from '@angular/router';

import { moment, problemDetail } from '../api';
import { ArticlesService } from '../articles/articles.service';
import { AuthService } from '../auth/auth.service';
import { giftable } from '../gifts/gifts.service';
import { t, tp } from '../i18n/i18n';
import { SortHeader, Sorting } from '@pta/webui-kit/sort';
import { Reward, RewardSettings, RewardsService } from './rewards.service';

/** The most months or sessions a gift may bring, as pta-customer allows. */
const MOST = { months: 12, sessions: 50 };

/** What clients get for the new clients they bring: the owner decides it; the staff see who got what. */
@Component({
  selector: 'pta-rewards-page',
  imports: [RouterLink, SortHeader],
  templateUrl: './rewards-page.html',
  styles: 'fieldset .form { align-items: end; }',
})
export class RewardsPage {
  private readonly service = inject(RewardsService);
  private readonly catalogue = inject(ArticlesService);
  protected readonly auth = inject(AuthService);

  protected readonly t = t;
  protected readonly tp = tp;
  protected readonly moment = moment;
  protected readonly most = MOST;

  protected readonly rewards = resource({ loader: () => this.service.list() });
  protected readonly sorting = new Sorting<Reward>('rewards', {
    client: (r) => r.client?.name, what: (r) => r.article, friend: (r) => r.friend?.name, day: (r) => r.earnedAt, state: (r) => r.state,
  }, { column: 'day', direction: 'descending' });
  protected readonly rows = computed(() => this.sorting.sort(this.rewards.hasValue() ? this.rewards.value() : []));

  /** the owner's to change; null: not known yet */
  protected readonly settings = signal<RewardSettings | null>(null);
  protected readonly forInvitations = signal(false);
  /** the subscriptions and passes that can be offered */
  protected readonly articles = signal<{ id: string; name: string; months: boolean }[]>([]);
  /** what is typed for each: empty, nothing */
  protected readonly amounts = signal<Record<string, string>>({});

  protected readonly busy = signal(false);
  protected readonly error = signal('');
  protected readonly done = signal('');

  constructor() {
    let asked = false;
    effect(() => {
      if (!this.auth.owner() || asked) return;
      asked = true;
      void this.run(async () => {
        const [settings, all] = await Promise.all([this.service.settings(), this.catalogue.list(null)]);
        this.articles.set(all.filter(giftable).map((a) => ({ id: a.id!, name: a.name, months: a.quotaMax == null })));
        this.show(settings);
      });
    });
  }

  protected type(id: string, value: string) {
    this.amounts.update((all) => ({ ...all, [id]: value }));
  }

  protected save() {
    const forGifts = Object.fromEntries(this.articles().map((a) => [a.id, Number(this.amounts()[a.id] || 0)] as const).filter(([, n]) => n > 0));
    return this.run(async () => {
      this.show(await this.service.save({ forInvitations: this.forInvitations(), forGifts }));
      this.done.set(t('invitations.saved'));
    });
  }

  protected what(r: Reward): string {
    if (r.kind === 'SESSION') return r.article ? t('rewards.sessionOf', { name: r.article }) : t('rewards.session');
    return tp(r.kind === 'MONTHS' ? 'rewards.months' : 'rewards.sessions', r.amount, { name: r.article ?? '' });
  }

  private show(settings: RewardSettings) {
    this.settings.set(settings);
    this.forInvitations.set(settings.forInvitations);
    this.amounts.set(Object.fromEntries(Object.entries(settings.forGifts).map(([id, n]) => [id, String(n)])));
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
