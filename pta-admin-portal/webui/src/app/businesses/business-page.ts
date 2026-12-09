import { Component, computed, effect, inject, input, signal } from '@angular/core';
import { Router, RouterLink } from '@angular/router';

import { problemDetail } from '../api';
import { Key, LANG_NAMES, t } from '../i18n/i18n';
import { Business, BusinessesService, BusinessInput, Host, LANGUAGES, OFFERINGS, Person, Portal, Role, ROLES } from './businesses.service';

const PORTALS: Portal[] = ['WWW', 'BACKOFFICE', 'WORKSPACE'];

/**
 * A business: registering it (its slug, for good) or changing its name, status, currency, offer and the hosts of its
 * portals; then the people working for it and their roles (owner, staff, coach). Its sign-in follows.
 */
@Component({
  selector: 'pta-business-page',
  imports: [RouterLink],
  templateUrl: './business-page.html',
})
export class BusinessPage {
  private readonly service = inject(BusinessesService);
  private readonly router = inject(Router);

  /** The business's slug from the route; undefined for a new one. */
  readonly id = input<string>();

  protected readonly isNew = computed(() => !this.id());
  protected readonly business = signal<Business | null>(null);
  protected readonly draft = signal<BusinessInput & { slug: string }>({
    slug: '', name: '', status: 'ACTIVE', currency: 'CHF', offerings: [], hosts: [], languages: [...LANGUAGES], defaultLanguage: 'en',
  });
  protected readonly person = signal<{ email: string; firstName: string; lastName: string; roles: Role[] }>({
    email: '', firstName: '', lastName: '', roles: [],
  });
  protected readonly error = signal<string | null>(null);
  protected readonly done = signal<string | null>(null);
  protected readonly busy = signal(false);
  protected readonly offerings = OFFERINGS;
  protected readonly portals = PORTALS;
  protected readonly roles = ROLES;
  protected readonly languages = LANGUAGES;
  protected readonly langNames = LANG_NAMES as Record<string, string>;
  protected readonly t = t;

  protected label(group: 'offerings' | 'portals' | 'roles', value: string): string {
    return t(`${group}.${value}` as Key);
  }

  protected toggleLanguage(language: string, on: boolean) {
    const kept = this.draft().languages.filter(l => l !== language);
    const languages = on ? LANGUAGES.filter(l => l === language || kept.includes(l)) : kept;
    const defaultLanguage = languages.includes(this.draft().defaultLanguage) ? this.draft().defaultLanguage : languages[0] ?? '';
    this.set({ languages, defaultLanguage });
  }

  constructor() {
    effect(() => {
      const id = this.id();
      if (id) this.service.one(id).then(b => this.show(b)).catch(e => this.error.set(problemDetail(e)));
    });
  }

  private show(b: Business) {
    this.business.set(b);
    const languages = b.languages?.length ? [...b.languages] : [...LANGUAGES];
    this.draft.set({ slug: b.id, name: b.name, status: b.status, currency: b.currency ?? 'CHF',
      offerings: [...b.offerings], hosts: b.hosts.map(h => ({ ...h })), languages,
      defaultLanguage: b.defaultLanguage && languages.includes(b.defaultLanguage) ? b.defaultLanguage : languages[0] });
  }

  protected set(changes: Partial<BusinessInput & { slug: string }>) {
    this.draft.update(d => ({ ...d, ...changes }));
  }

  protected toggleOffering(offering: string, on: boolean) {
    const offerings = this.draft().offerings.filter(o => o !== offering);
    this.set({ offerings: on ? [...offerings, offering] : offerings });
  }

  protected addHost() {
    this.set({ hosts: [...this.draft().hosts, { host: '', portal: 'WWW' }] });
  }

  protected setHost(index: number, changes: Partial<Host>) {
    this.set({ hosts: this.draft().hosts.map((h, i) => (i === index ? { ...h, ...changes } : h)) });
  }

  protected removeHost(index: number) {
    this.set({ hosts: this.draft().hosts.filter((_, i) => i !== index) });
  }

  protected async save() {
    const { slug, ...input } = this.draft();
    await this.run(async () => {
      const saved = await this.service.save(slug.trim(), { ...input, hosts: input.hosts.filter(h => h.host.trim()) });
      this.show(saved);
      if (this.isNew()) await this.router.navigate(['/businesses', saved.id]);
      return t('business.saved', { name: saved.name });
    });
  }

  protected setPerson(changes: Partial<{ email: string; firstName: string; lastName: string; roles: Role[] }>) {
    this.person.update(p => ({ ...p, ...changes }));
  }

  protected toggleNewRole(role: Role, on: boolean) {
    const roles = this.person().roles.filter(r => r !== role);
    this.setPerson({ roles: on ? [...roles, role] : roles });
  }

  protected async addPerson() {
    const p = this.person();
    await this.run(async () => {
      this.show(await this.service.person(this.business()!.id, p));
      this.person.set({ email: '', firstName: '', lastName: '', roles: [] });
      return t('business.worksNow', { email: p.email });
    });
  }

  /** Gives or takes a role from someone; without any role left, they no longer work for the business. */
  protected async toggleRole(person: Person, role: Role, on: boolean) {
    const roles = on ? [...person.roles, role] : person.roles.filter(r => r !== role);
    await this.run(async () => {
      this.show(await this.service.person(this.business()!.id, { email: person.email!, roles }));
      return roles.length
        ? t('business.hasRoles', { email: person.email!, roles: roles.map(r => this.label('roles', r)).join(', ') })
        : t('business.leftBusiness', { email: person.email! });
    });
  }

  protected name(p: Person): string {
    return [p.firstName, p.lastName].filter(Boolean).join(' ');
  }

  private async run(work: () => Promise<string>) {
    this.busy.set(true);
    this.error.set(null);
    this.done.set(null);
    try {
      this.done.set(await work());
    } catch (e) {
      this.error.set(problemDetail(e));
    } finally {
      this.busy.set(false);
    }
  }
}
