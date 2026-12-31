import { Component, computed, effect, inject, linkedSignal, resource, signal } from '@angular/core';
import { RouterLink } from '@angular/router';

import { moment, problemDetail } from '../api';
import { ArticlesService } from '../articles/articles.service';
import { AuthService } from '../auth/auth.service';
import { type Key, lang, LANG_NAMES, languages, t, tp } from '../i18n/i18n';
import { SortHeader, Sorting } from '@pta/webui-kit/sort';
import { Invitation, InvitationSettings, InvitationsService } from './invitations.service';

/**
 * Invitations of new clients: a link by e-mail, a free session of their choice once registered. The owner decides which
 * sessions are offered.
 */
@Component({
  selector: 'pta-invitations-page',
  imports: [RouterLink, SortHeader],
  templateUrl: './invitations-page.html',
})
export class InvitationsPage {
  private readonly service = inject(InvitationsService);
  private readonly articles = inject(ArticlesService);
  protected readonly auth = inject(AuthService);

  protected readonly t = t;
  protected readonly tp = tp;
  protected readonly moment = moment;
  protected readonly languages = languages;
  protected readonly langNames = LANG_NAMES;

  protected readonly kinds: Record<Invitation['inviterKind'], Key> = {
    OWNER: 'invitations.owner', STAFF: 'invitations.staff', COACH: 'invitations.coach', CUSTOMER: 'invitations.client',
  };

  protected inviter(invitation: Invitation): string {
    return invitation.inviter ?? (invitation.inviterKind === 'CUSTOMER' ? t('customer.former') : '');
  }

  protected readonly invitations = resource({ loader: () => this.service.list() });
  protected readonly sorting = new Sorting<Invitation>('invitations', {
    address: (i) => i.address ?? i.customer?.name, by: (i) => this.inviter(i), sent: (i) => i.sentAt, state: (i) => i.state,
  }, { column: 'sent', direction: 'descending' });
  protected readonly rows = computed(() => this.sorting.sort(this.invitations.hasValue() ? this.invitations.value() : []));

  protected readonly settings = signal<InvitationSettings | null>(null);
  /** the sessions on sale, and those offered already; the owner's to choose from */
  protected readonly sessions = signal<{ id: string; name: string }[]>([]);
  protected readonly chosen = signal<string[]>([]);
  /** clients invite too, so many times a year each */
  protected readonly clientsMay = signal(false);
  protected readonly perClient = signal(5);
  protected readonly perCoach = signal(5);
  protected readonly perStaff = signal(5);
  /** how many more people a member of the staff may invite this year; undefined: no limit, or not known */
  protected readonly left = signal<number | undefined>(undefined);

  protected readonly address = signal('');
  /** the e-mail's: the site's, whenever that changes, until another is picked */
  protected readonly language = linkedSignal<string>(() => lang());
  protected readonly busy = signal(false);
  protected readonly error = signal('');
  protected readonly done = signal('');

  constructor() {
    void this.run(async () => this.show(await this.service.settings()));
    effect(() => {
      if (this.auth.me() && !this.auth.owner()) void this.count();
    });
    let asked = false;
    effect(() => {
      if (!this.auth.owner() || !this.settings() || asked) return;
      asked = true;
      void this.run(async () => {
        const all = await this.articles.list('SESSION');
        this.sessions.set(all.filter((a) => a.onSale || this.chosen().includes(a.id!)).map((a) => ({ id: a.id!, name: a.name })));
      });
    });
  }

  protected send() {
    const address = this.address().trim();
    if (address) return this.sendTo(address, this.language(), () => this.address.set(''));
    return;
  }

  protected again(i: Invitation) {
    return this.sendTo(i.address!, i.language);
  }

  protected cancel(i: Invitation) {
    return this.run(async () => {
      await this.service.cancel(i.id);
      this.done.set(t('invitations.cancelled', { address: i.address ?? '' }));
      this.invitations.reload();
    });
  }

  protected toggle(id: string, offered: boolean) {
    this.chosen.update((all) => (offered ? [...all, id] : all.filter((x) => x !== id)));
  }

  protected saveSettings() {
    return this.run(async () => {
      this.show(await this.service.save({
        sessions: this.chosen(), clientsMayInvite: this.clientsMay(),
        perClientPerYear: this.clientsMay() ? this.perClient() : this.settings()!.perClientPerYear,
        perCoachPerYear: this.perCoach(), perStaffPerYear: this.perStaff(),
      }));
      this.done.set(t('invitations.saved'));
    });
  }

  private sendTo(address: string, language: string, sent = () => {}) {
    return this.run(async () => {
      const { address: to } = await this.service.send(address, language);
      sent();
      this.done.set(t('invitations.sent', { address: to }));
      this.invitations.reload();
      if (!this.auth.owner()) await this.count();
    });
  }

  /** The limit is the service's to keep: not known, the form stays. */
  private async count() {
    this.left.set(await this.service.left().catch(() => undefined));
  }

  private show(settings: InvitationSettings) {
    this.settings.set(settings);
    this.chosen.set(settings.sessions);
    this.clientsMay.set(settings.clientsMayInvite);
    this.perClient.set(settings.perClientPerYear);
    this.perCoach.set(settings.perCoachPerYear);
    this.perStaff.set(settings.perStaffPerYear);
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
