import { Component, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';

import { moment, problemDetail } from '../api';
import { t } from '../i18n/i18n';
import { ProfilesService, ToReview } from './profiles.service';

/** The training profiles of the business's clients waiting for a coach's review, the oldest first. */
@Component({
  selector: 'pta-profiles-page',
  imports: [RouterLink],
  templateUrl: './profiles-page.html',
})
export class ProfilesPage {
  private readonly service = inject(ProfilesService);
  protected readonly t = t;
  protected readonly moment = moment;
  protected readonly list = signal<ToReview[] | null>(null);
  protected readonly error = signal<string | null>(null);

  constructor() {
    this.service.toReview().then(l => this.list.set(l)).catch(e => this.error.set(problemDetail(e)));
  }
}
