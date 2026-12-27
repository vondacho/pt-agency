import { HttpClient, HttpErrorResponse, httpResource } from '@angular/common/http';
import { Component, computed, inject, linkedSignal, signal } from '@angular/core';
import { firstValueFrom } from 'rxjs';

import { type Key, lang, LANG_NAMES, languages, multilingual, t, tp } from '../i18n/i18n';
import { shortDate } from '../me/my-space.model';
import { problemDetail } from '../sessions/booking-actions.service';

/** The participant's invitations, as served by `/api/me/invitations`. */
export interface MyInvitations {
  /** the owner lets clients invite */
  open: boolean;
  /** how many they may still send this year */
  left: number;
  /** they get a free session for each friend who books theirs */
  rewarded?: boolean;
  sent: Sent[];
}

interface Sent {
  id: string;
  /** none once its link no longer works: it is then forgotten */
  address?: string;
  state: 'SENT' | 'USED' | 'CANCELLED' | 'EXPIRED';
  sentAt: string;
  expiresAt: string;
}

/** The refusals said in the visitor's language. */
const REFUSED: Record<string, Key> = {
  InvalidAddress: 'invite.invalid', AddressNotInvitable: 'invite.notInvitable', InvitationLimitReached: 'invite.noneLeft',
  ClientsMayNotInvite: 'invite.closed', InvitationsUnavailable: 'invite.closed',
};
const STATES: Record<Sent['state'], Key> = {
  SENT: 'invite.waiting', USED: 'invite.registered', EXPIRED: 'invite.expired', CANCELLED: 'invite.cancelled',
};
/** How many of theirs are listed. */
const LISTED = 10;

/**
 * In the participant's space: invite a friend by e-mail, who gets a free session. Not there where the owner does not let
 * clients invite, unless the participant sent some before.
 */
@Component({
  selector: 'pta-invite-panel',
  template: `
    @if (mine(); as m) {
      <section class="invite" aria-labelledby="invite-title">
        <h2 id="invite-title">{{ t('invite.title') }}</h2>
        @if (done(); as message) { <p class="done" role="status">{{ message }}</p> }
        @if (error(); as message) { <p class="problem" role="alert">{{ message }}</p> }
        @if (!m.open) {
          <p>{{ t('invite.closed') }}</p>
        } @else if (m.left === 0) {
          <p>{{ t('invite.noneLeft') }}</p>
        } @else {
          <p>{{ t('invite.lead') }} @if (m.rewarded) { <strong>{{ t('reward.forInvitation') }}</strong> }</p>
          <form (submit)="$event.preventDefault(); send()">
            <label>{{ t('invite.address') }}
              <input type="email" name="address" required maxlength="254" autocomplete="off" [value]="address()" (input)="address.set($any($event.target).value)">
            </label>
            @if (multilingual()) {
              <label>{{ t('invite.language') }}
                <select name="language" (change)="language.set($any($event.target).value)">
                  @for (l of languages(); track l) { <option [value]="l" [selected]="l === language()">{{ langNames[l] }}</option> }
                </select>
              </label>
            }
            <button type="submit" class="send" [disabled]="busy() || !address().trim()">{{ t('invite.send') }}</button>
          </form>
          <p class="meta">{{ tp('invite.left', m.left) }} {{ t('invite.rule') }}</p>
        }
        @if (m.sent.length) {
          <ul>
            @for (i of m.sent.slice(0, listed); track i.id) {
              <li [attr.data-invitation]="i.id">
                <div>
                  <span class="whom">{{ i.address ?? t('invite.forgotten') }}</span>
                  <span class="meta">{{ t(states[i.state]) }} · {{ i.state === 'SENT' ? t('invite.until', { date: shortDate(i.expiresAt) }) : t('invite.sentOn', { date: shortDate(i.sentAt) }) }}</span>
                </div>
                @if (i.state === 'SENT') {
                  <button type="button" class="link" [disabled]="busy()" [attr.aria-label]="t('invite.cancelOf', { address: i.address ?? '' })" (click)="cancel(i)">{{ t('invite.cancel') }}</button>
                }
              </li>
            }
          </ul>
        }
      </section>
    }
  `,
  styles: `
    .invite { padding: 1rem 1.1rem; border: 1px solid var(--border); border-radius: var(--radius); background: var(--surface); }
    h2 { margin: 0 0 0.75rem; font-size: 1.05rem; }
    p { margin: 0 0 0.75rem; font-size: 0.9rem; line-height: 1.5; }
    form { display: flex; flex-wrap: wrap; align-items: end; gap: 0.6rem; margin-bottom: 0.75rem; }
    label { display: grid; flex: 1 1 100%; gap: 0.25rem; font-size: 0.85rem; color: var(--text-secondary); }
    label:has(select) { flex: 1 1 8rem; }
    input, select {
      box-sizing: border-box; width: 100%; min-width: 0; padding: 0.5rem 0.6rem; border: 1px solid var(--border);
      border-radius: 0.45rem; background: var(--bg); color: var(--text); font: inherit; font-size: 1rem;
    }
    .send {
      padding: 0.55rem 1rem; border: 1px solid var(--accent); border-radius: 999px; background: var(--accent);
      color: var(--on-accent); font: inherit; font-size: 0.85rem; font-weight: 600; cursor: pointer;
    }
    .send:disabled { opacity: 0.6; cursor: default; }
    .meta { font-size: 0.85rem; color: var(--text-secondary); }
    .done { color: var(--positive); }
    .problem { color: var(--caution); }
    ul { margin: 0; padding: 0; list-style: none; }
    li { display: flex; align-items: center; justify-content: space-between; gap: 1rem; padding: 0.6rem 0; border-top: 1px solid var(--border); }
    li div { display: grid; min-width: 0; }
    .whom { overflow-wrap: anywhere; font-weight: 600; }
    .link { padding: 0; border: 0; background: none; color: var(--accent); font: inherit; font-size: 0.85rem; text-decoration: underline; cursor: pointer; }
  `,
})
export class InvitePanel {
  private readonly http = inject(HttpClient);
  private readonly invitations = httpResource<MyInvitations>(() => '/api/me/invitations');

  protected readonly t = t;
  protected readonly tp = tp;
  protected readonly shortDate = shortDate;
  protected readonly languages = languages;
  protected readonly multilingual = multilingual;
  protected readonly langNames = LANG_NAMES;
  protected readonly states = STATES;
  protected readonly listed = LISTED;

  protected readonly mine = computed(() => {
    const m = this.invitations.hasValue() ? this.invitations.value() : undefined;
    return m && (m.open || m.sent.length) ? m : undefined;
  });
  protected readonly address = signal('');
  /** the e-mail's: the site's, whenever that changes, until another is picked */
  protected readonly language = linkedSignal<string>(() => lang());
  protected readonly busy = signal(false);
  protected readonly done = signal('');
  protected readonly error = signal('');

  protected send() {
    const address = this.address().trim();
    if (!address) return;
    void this.run(async () => {
      await firstValueFrom(this.http.post('/api/me/invitations', { address, language: this.language() }));
      this.address.set('');
      this.done.set(t('invite.sent', { address }));
    });
  }

  protected cancel(i: Sent) {
    void this.run(async () => {
      await firstValueFrom(this.http.delete(`/api/me/invitations/${i.id}`));
      this.done.set(t('invite.cancelledNow', { address: i.address ?? '' }));
    });
  }

  private async run(action: () => Promise<void>) {
    this.busy.set(true);
    this.done.set('');
    this.error.set('');
    try {
      await action();
    } catch (e) {
      const refused = e instanceof HttpErrorResponse ? REFUSED[(e.error as { code?: string } | null)?.code ?? ''] : undefined;
      this.error.set(refused ? t(refused) : problemDetail(e));
    } finally {
      this.busy.set(false);
      this.invitations.reload();
    }
  }
}
