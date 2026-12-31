import { Component, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';

import { t } from '../i18n/i18n';
import { MySubscriptionsService } from '../me/my-space.service';
import { problemDetail } from '../sessions/booking-actions.service';
import { InvitationService } from './invitation.service';

/** In the participant's space, once registered with an invitation: what became of their free session. */
@Component({
  selector: 'pta-invitation-notice',
  imports: [RouterLink],
  template: `
    @if (invitation.outcome(); as outcome) {
      <div class="notice is-offer" role="status">
        <p>
          @switch (outcome) {
            @case ('GIVEN') { {{ t('invitation.given') }} <a routerLink="/sessions">{{ t('common.seeSessions') }}</a> }
            @case ('REFUSED') { {{ t('invitation.refused') }} }
            @case ('FAILED') { {{ error() || t('invitation.failed') }}
              <button type="button" class="link" [disabled]="busy()" (click)="again()">{{ t('common.tryAgain') }}</button> }
          }
        </p>
        @if (outcome !== 'FAILED') {
          <button type="button" class="link" (click)="invitation.forget()">{{ t('invitation.close') }}</button>
        }
      </div>
    }
  `,
})
export class InvitationNotice {
  protected readonly t = t;
  protected readonly invitation = inject(InvitationService);
  private readonly subscriptions = inject(MySubscriptionsService);
  protected readonly busy = signal(false);
  protected readonly error = signal('');

  protected async again() {
    this.busy.set(true);
    this.error.set('');
    try {
      await this.invitation.again();
      this.subscriptions.subscriptions.reload();
    } catch (e) {
      this.error.set(problemDetail(e));
    } finally {
      this.busy.set(false);
    }
  }
}
