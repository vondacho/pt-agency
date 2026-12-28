import { Component, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';

import { t } from '../i18n/i18n';
import { MySubscriptionsService } from '../me/my-space.service';
import { problemDetail } from '../sessions/booking-actions.service';
import { GiftService } from './gift.service';

/** In the participant's space: the gift that waits, when they opened its link before signing in; then what became of it. */
@Component({
  selector: 'pta-gift-notice',
  imports: [RouterLink],
  template: `
    @if (gift.outcome(); as outcome) {
      <div class="notice" role="status">
        <p>
          @switch (outcome) {
            @case ('GIVEN') { {{ t('gift.given') }} <a routerLink="/sessions">{{ t('common.seeSessions') }}</a> }
            @case ('REFUSED') { {{ t('gift.refused') }} }
            @case ('FAILED') { {{ error() || t('gift.failed') }}
              <button type="button" [disabled]="busy()" (click)="again()">{{ t('common.tryAgain') }}</button> }
          }
        </p>
        @if (outcome !== 'FAILED') {
          <button type="button" (click)="gift.forget()">{{ t('invitation.close') }}</button>
        }
      </div>
    } @else if (gift.token()) {
      <div class="notice" role="status">
        <p>{{ t('gift.waiting') }} <a routerLink="/gift">{{ t('gift.see') }}</a></p>
        <button type="button" (click)="gift.forget()">{{ t('gift.notNow') }}</button>
      </div>
    }
  `,
  styles: `
    .notice {
      display: flex; flex-wrap: wrap; align-items: center; justify-content: space-between; gap: 0.5rem 1rem;
      margin-bottom: 1rem; padding: 0.8rem 1.1rem; border: 1px solid var(--accent); border-radius: var(--radius); background: var(--surface);
    }
    p { margin: 0; line-height: 1.5; }
    a, button { color: var(--accent); }
    button { padding: 0; border: 0; background: none; font: inherit; text-decoration: underline; cursor: pointer; }
  `,
})
export class GiftNotice {
  protected readonly t = t;
  protected readonly gift = inject(GiftService);
  private readonly subscriptions = inject(MySubscriptionsService);
  protected readonly busy = signal(false);
  protected readonly error = signal('');

  protected async again() {
    this.busy.set(true);
    this.error.set('');
    try {
      await this.gift.take();
      this.subscriptions.subscriptions.reload();
    } catch (e) {
      this.error.set(problemDetail(e));
    } finally {
      this.busy.set(false);
    }
  }
}
