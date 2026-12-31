import { Component, computed, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';

import { AuthService } from '../auth/auth.service';
import { t } from '../i18n/i18n';
import { shortDate } from '../me/my-space.model';
import { problemDetail } from '../sessions/booking-actions.service';
import { ClosureService } from './closure.service';
import { MyData } from './my-data';

/** In place of My space while the account is closed: the client opens it again, unless the business closed it. */
@Component({
  selector: 'pta-closed-account',
  imports: [MyData, RouterLink],
  providers: [ClosureService],
  styleUrl: './account.scss',
  template: `
    <section aria-labelledby="closed-title">
      <h1 id="closed-title">{{ t('account.closed') }}</h1>
      <p>{{ t(me().closed === 'OWNER' ? 'account.byBusiness' : 'account.closedText') }}</p>
      @if (keptUntil(); as day) { <p>{{ t('account.keptUntil', { date: shortDate(day) }) }}</p> }
      <p class="buttons">
        @if (me().closed === 'OWNER') {
          <a class="action is-primary" routerLink="/contact">{{ t('footer.contact') }}</a>
        } @else {
          <button type="button" class="action is-primary" [disabled]="opening()" (click)="open()">{{ t(opening() ? 'account.opening' : 'account.open') }}</button>
        }
      </p>
      @if (error(); as message) { <p class="problem" role="alert">{{ message }}</p> }
      <pta-my-data when="closed" />
    </section>
  `,
})
export class ClosedAccount {
  private readonly service = inject(ClosureService);
  protected readonly t = t;
  protected readonly shortDate = shortDate;
  protected readonly me = inject(AuthService).me;
  protected readonly keptUntil = computed(() => (this.service.closure.hasValue() ? this.service.closure.value().keptUntil : undefined));
  protected readonly opening = signal(false);
  protected readonly error = signal<string | null>(null);

  protected async open() {
    this.opening.set(true);
    this.error.set(null);
    try {
      await this.service.open();
    } catch (e) {
      this.error.set(problemDetail(e));
    } finally {
      this.opening.set(false);
    }
  }
}
