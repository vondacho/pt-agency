import { HttpClient, HttpErrorResponse, httpResource } from '@angular/common/http';
import { afterRenderEffect, Component, computed, ElementRef, inject, input, output, signal } from '@angular/core';
import { firstValueFrom } from 'rxjs';

import { type Key, t, tp } from '../i18n/i18n';
import { Texts, translated } from '../i18n/translated';
import { shortDate } from '../me/my-space.model';
import { problemDetail } from '../sessions/booking-actions.service';

/** What the participant got for a new client they brought, as served by `/api/me/rewards`. */
export interface MyReward {
  id: string;
  /** one session to choose, months of a subscription, or sessions of a pass */
  kind: 'SESSION' | 'MONTHS' | 'SESSIONS';
  amount: number;
  state: 'TO_CHOOSE' | 'GIVEN' | 'EXPIRED';
  /** the session chosen, or the subscription or pass */
  name?: string;
  names?: Texts;
  chooseBefore?: string;
  from?: string;
  to?: string;
  sessions: { id: string; name: string; names?: Texts }[];
}

const REFUSED: Record<string, Key> = {
  FreePassAlreadyHeld: 'reward.held', SessionNotOffered: 'reward.notOffered', RewardNotOpen: 'reward.notOpen',
};
/** How many of theirs are listed; every one to choose is. */
const LISTED = 5;

/** In the participant's space: what they got for the new clients they brought, once there is any; a free session is theirs to choose. */
@Component({
  selector: 'pta-my-rewards',
  template: `
    @if (listed().length) {
      <section class="rewards" aria-labelledby="rewards-title">
        <h2 id="rewards-title">{{ t('reward.mine') }}</h2>
        @if (done(); as said) { <p class="done" role="status">{{ said }}</p> }
        @if (error(); as said) { <p class="problem" role="alert">{{ said }}</p> }
        <ul>
          @for (r of listed(); track r.id) {
            <li [attr.data-reward]="r.id">
              <div>
                <span class="what">{{ what(r) }}</span>
                @switch (r.state) {
                  @case ('TO_CHOOSE') { <span class="meta">{{ t('reward.chooseBefore', { date: shortDate(r.chooseBefore!) }) }}</span> }
                  @case ('GIVEN') { <span class="meta">{{ t('reward.valid', { from: shortDate(r.from!), to: shortDate(r.to!) }) }}</span> }
                  @case ('EXPIRED') { <span class="meta">{{ t('reward.expired') }}</span> }
                }
              </div>
              @if (r.state === 'TO_CHOOSE') {
                @if (r.sessions.length) {
                  <form (submit)="$event.preventDefault(); choose(r)">
                    <label>{{ t('reward.session') }}
                      <select [name]="r.id" required (change)="picked.set({ reward: r.id, session: $any($event.target).value })">
                        <option value="" [selected]="!chosen(r)">{{ t('reward.pick') }}</option>
                        @for (s of r.sessions; track s.id) { <option [value]="s.id" [selected]="s.id === chosen(r)">{{ translated(s.name, s.names) }}</option> }
                      </select>
                    </label>
                    <button type="submit" class="send" [disabled]="busy() || !chosen(r)">{{ t('reward.choose') }}</button>
                    <p>{{ t('reward.month') }}</p>
                  </form>
                } @else { <p>{{ t('reward.noSession') }}</p> }
              }
            </li>
          }
        </ul>
      </section>
    } @else if (choosing() && rewards.error()) {
      <section class="rewards" aria-labelledby="rewards-title">
        <h2 id="rewards-title">{{ t('reward.mine') }}</h2>
        <p class="problem" role="alert">{{ t('reward.unavailable') }}
          <button type="button" class="link" (click)="rewards.reload()">{{ t('common.tryAgain') }}</button></p>
      </section>
    }
  `,
  styles: `
    .rewards { padding: 1rem 1.1rem; border: 1px solid var(--border); border-radius: var(--radius); background: var(--surface); }
    h2 { margin: 0 0 0.75rem; font-size: 1.05rem; }
    ul { margin: 0; padding: 0; list-style: none; }
    li { display: flex; flex-wrap: wrap; align-items: center; justify-content: space-between; gap: 0.5rem 1rem; padding: 0.6rem 0; border-top: 1px solid var(--border); }
    li:first-child { border-top: 0; }
    li > div { display: grid; flex: 1 1 10rem; min-width: 0; }
    form { display: flex; flex-basis: 100%; flex-wrap: wrap; align-items: end; gap: 0.6rem; }
    label { display: grid; flex: 1 1 12rem; min-width: 0; gap: 0.25rem; font-size: 0.85rem; color: var(--text-secondary); }
    select {
      box-sizing: border-box; width: 100%; min-width: 0; padding: 0.5rem 0.6rem; border: 1px solid var(--border);
      border-radius: 0.45rem; background: var(--bg); color: var(--text); font: inherit; font-size: 1rem;
    }
    p { flex-basis: 100%; margin: 0; font-size: 0.85rem; line-height: 1.5; color: var(--text-secondary); }
    .problem { color: var(--caution); }
    .link { padding: 0; border: 0; background: none; color: var(--accent); font: inherit; text-decoration: underline; cursor: pointer; }
    .done { color: var(--positive); }
    .what { font-weight: 600; }
    .meta { font-size: 0.85rem; color: var(--text-secondary); }
    .send {
      padding: 0.55rem 1rem; border: 1px solid var(--accent); border-radius: 999px; background: var(--accent);
      color: var(--on-accent); font: inherit; font-size: 0.85rem; font-weight: 600; cursor: pointer;
    }
    .send:disabled { opacity: 0.6; cursor: default; }
  `,
})
export class MyRewards {
  private readonly http = inject(HttpClient);
  /** those who come to choose one are told when they cannot be read; the others miss nothing */
  protected readonly rewards = httpResource<MyReward[]>(() => '/api/me/rewards', { defaultValue: [] });

  /** come from the e-mail to choose a session */
  readonly choosing = input(false);
  /** they have a session more */
  readonly taken = output<void>();

  protected readonly t = t;
  protected readonly translated = translated;
  protected readonly shortDate = shortDate;
  /** Those to choose first, then the latest. */
  protected readonly listed = computed(() => {
    const all = this.rewards.hasValue() ? this.rewards.value() : [];
    const open = all.filter(r => r.state === 'TO_CHOOSE');
    return [...open, ...all.filter(r => r.state !== 'TO_CHOOSE')].slice(0, Math.max(LISTED, open.length));
  });
  protected readonly picked = signal<{ reward: string; session: string } | null>(null);
  protected readonly busy = signal(false);
  protected readonly done = signal('');
  protected readonly error = signal('');

  constructor() {
    const host = inject<ElementRef<HTMLElement>>(ElementRef).nativeElement;
    let shown = false;
    afterRenderEffect(() => {
      if (shown || !this.choosing() || !(this.rewards.error() || this.listed().some(r => r.state === 'TO_CHOOSE'))) return;
      shown = true;
      host.scrollIntoView?.({ block: 'center' });
    });
  }

  /** The session picked for it; none: ''. */
  protected chosen(r: MyReward): string {
    const picked = this.picked();
    return picked?.reward === r.id ? picked.session : '';
  }

  protected what(r: MyReward): string {
    const name = r.name ? translated(r.name, r.names) : '';
    if (r.kind === 'SESSION') return name ? t('home.freeSession', { name }) : t('reward.oneSession');
    return tp(r.kind === 'MONTHS' ? 'reward.months' : 'reward.sessions', r.amount, { name });
  }

  protected async choose(r: MyReward) {
    const session = r.sessions.find(s => s.id === this.chosen(r));
    if (!session || this.busy()) return;
    this.busy.set(true);
    this.done.set('');
    this.error.set('');
    try {
      await firstValueFrom(this.http.post(`/api/me/rewards/${r.id}/choice`, { session: session.id }));
      this.picked.set(null);
      this.done.set(t('reward.taken', { name: translated(session.name, session.names) }));
      this.taken.emit();
    } catch (e) {
      const refused = e instanceof HttpErrorResponse ? REFUSED[(e.error as { code?: string } | null)?.code ?? ''] : undefined;
      this.error.set(refused ? t(refused) : problemDetail(e));
    } finally {
      this.busy.set(false);
      this.rewards.reload();
    }
  }
}
