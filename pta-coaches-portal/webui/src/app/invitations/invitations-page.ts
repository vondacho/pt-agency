import { Component, computed, inject, linkedSignal, resource, signal } from '@angular/core';

import { moment, problemDetail } from '../api';
import { lang, LANG_NAMES, languages, t, tp } from '../i18n/i18n';
import { SortHeader, Sorting } from '@pta/webui-kit/sort';
import { Invitation, InvitationsService } from './invitations.service';

/** The invitations of new clients the coach sends: a link by e-mail, a free session of their choice once registered. */
@Component({
  selector: 'pta-invitations-page',
  imports: [SortHeader],
  templateUrl: './invitations-page.html',
})
export class InvitationsPage {
  private readonly service = inject(InvitationsService);

  protected readonly t = t;
  protected readonly tp = tp;
  protected readonly moment = moment;
  protected readonly languages = languages;
  protected readonly langNames = LANG_NAMES;

  protected readonly invitations = resource({ loader: () => this.service.mine() });
  protected readonly mine = computed(() => (this.invitations.hasValue() ? this.invitations.value() : undefined));
  protected readonly sorting = new Sorting<Invitation>('invitations', {
    address: (i) => i.address ?? i.customer, sent: (i) => i.sentAt, state: (i) => i.state,
  }, { column: 'sent', direction: 'descending' });
  protected readonly rows = computed(() => this.sorting.sort(this.mine()?.sent ?? []));

  protected readonly address = signal('');
  /** the e-mail's: the site's, whenever that changes, until another is picked */
  protected readonly language = linkedSignal<string>(() => lang());
  protected readonly busy = signal(false);
  protected readonly error = signal('');
  protected readonly done = signal('');

  protected send() {
    const address = this.address().trim();
    if (address) void this.sendTo(address, this.language(), () => this.address.set(''));
  }

  protected again(i: Invitation) {
    void this.sendTo(i.address!, i.language);
  }

  protected cancel(i: Invitation) {
    void this.run(async () => {
      await this.service.cancel(i.id);
      this.done.set(t('invitations.cancelledNow', { address: i.address ?? '' }));
    });
  }

  private sendTo(address: string, language: string, sent = () => {}) {
    return this.run(async () => {
      const { address: to } = await this.service.send(address, language);
      sent();
      this.done.set(t('invitations.sent', { address: to }));
    });
  }

  private async run(action: () => Promise<void>) {
    this.busy.set(true);
    this.error.set('');
    this.done.set('');
    try {
      await action();
      this.invitations.reload();
    } catch (e) {
      this.error.set(problemDetail(e));
    } finally {
      this.busy.set(false);
    }
  }
}
