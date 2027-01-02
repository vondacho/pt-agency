import { Component, computed, ElementRef, inject, resource, signal, viewChild } from '@angular/core';
import { RouterLink } from '@angular/router';

import { problemDetail } from '../api';
import { AuthService } from '../auth/auth.service';
import { t, tp } from '../i18n/i18n';
import { Member, Role, TeamService } from './team.service';

/** Who works for the business: its owner adds coaches and staff, changes what they are, and removes them. */
@Component({
  selector: 'pta-team-page',
  imports: [RouterLink],
  templateUrl: './team-page.html',
  styleUrl: './team-page.scss',
})
export class TeamPage {
  private readonly service = inject(TeamService);
  protected readonly auth = inject(AuthService);
  private readonly form = viewChild<ElementRef<HTMLElement>>('form');

  protected readonly t = t;
  protected readonly problemDetail = problemDetail;

  protected readonly team = resource({
    params: () => (this.auth.owner() ? {} : undefined),
    loader: () => this.service.read(),
  });
  protected readonly members = computed(() => (this.team.hasValue() ? this.team.value().members : []));
  protected readonly withoutAccess = computed(() => (this.team.hasValue() ? this.team.value().withoutAccess : []));

  protected readonly firstName = signal('');
  protected readonly lastName = signal('');
  protected readonly address = signal('');
  protected readonly roles = signal<Role[]>([]);
  /** the instructor who gets access; none: someone new */
  protected readonly instructor = signal<{ id: string; name: string } | null>(null);

  /** whose roles are being changed, and what they would be */
  protected readonly changing = signal<{ id: string; roles: Role[] } | null>(null);
  protected readonly busy = signal(false);
  protected readonly error = signal('');
  protected readonly done = signal('');

  protected toggle(role: Role, on: boolean) {
    this.roles.update((all) => (on ? [...all, role] : all.filter((r) => r !== role)));
  }

  protected toggleOf(role: Role, on: boolean) {
    this.changing.update((c) => c && { ...c, roles: on ? [...c.roles, role] : c.roles.filter((r) => r !== role) });
  }

  protected giveAccess(instructor: { id: string; name: string }) {
    const [first, ...rest] = instructor.name.split(' ');
    this.instructor.set(instructor);
    this.firstName.set(first);
    this.lastName.set(rest.join(' '));
    this.address.set('');
    this.roles.set(['coach']);
    this.form()?.nativeElement.scrollIntoView?.({ block: 'center' });
    this.form()?.nativeElement.querySelector<HTMLInputElement>('input[name=address]')?.focus();
  }

  protected clear() {
    this.instructor.set(null);
    this.firstName.set('');
    this.lastName.set('');
    this.address.set('');
    this.roles.set([]);
  }

  protected add() {
    return this.run(async () => {
      const { name, told } = await this.service.add({
        firstName: this.firstName(), lastName: this.lastName(), address: this.address(), roles: this.roles(),
        ...(this.instructor() ? { instructor: this.instructor()!.id } : {}),
      });
      this.clear();
      this.done.set(t(told ? 'team.added' : 'team.addedNotTold', { name }));
    });
  }

  protected change(m: Member) {
    this.changing.set({ id: m.id, roles: (['coach', 'staff'] as const).filter((role) => m[role]) });
  }

  protected save(m: Member) {
    const { roles } = this.changing()!;
    return this.run(async () => {
      if (m.coach && !roles.includes('coach') && !await this.agreed(m, 'team.confirmNotCoach')) return;
      const { told } = await this.service.change(m.id, roles);
      this.changing.set(null);
      this.done.set(t(told ? 'team.saved' : 'team.addedNotTold', { name: m.name }) + (m.staff && !roles.includes('staff') ? ` ${t('team.soon')}` : ''));
    });
  }

  protected remove(m: Member) {
    return this.run(async () => {
      if (!await this.agreed(m, 'team.confirmRemove')) return;
      await this.service.remove(m.id);
      this.changing.set(null);
      this.done.set(t('team.removed', { name: m.name }) + (m.staff ? ` ${t('team.soon')}` : ''));
    });
  }

  protected again(m: Member) {
    return this.run(async () => {
      await this.service.invite(m.id);
      this.done.set(t('team.sentAgain', { name: m.name }));
    });
  }

  /** They lost their phone. */
  protected resetSecondFactor(m: Member) {
    return this.run(async () => {
      if (!confirm(t('secondFactor.confirm', { name: m.name }))) return;
      const { told } = await this.service.resetSecondFactor(m.id);
      this.done.set(t(told ? 'secondFactor.done' : 'secondFactor.notTold', { name: m.name }));
    });
  }

  /** The owner is told first how many sessions will need someone else. */
  private async agreed(m: Member, question: 'team.confirmRemove' | 'team.confirmNotCoach'): Promise<boolean> {
    const sessions = m.coach ? await this.service.departure(m.id) : 0;
    return confirm([t(question, { name: m.name }), ...(sessions ? [tp('team.sessions', sessions)] : [])].join('\n\n'));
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
      // also after a failure: a change may have stopped halfway
      this.team.reload();
      this.busy.set(false);
    }
  }
}
