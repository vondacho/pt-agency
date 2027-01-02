import { Component, computed, effect, inject, input, signal } from '@angular/core';
import { Router, RouterLink } from '@angular/router';

import { problemDetail } from '../api';
import { Key, LANG_NAMES, t, tp } from '../i18n/i18n';
import {
  BRAND_FILE, BRAND_FILES, BrandFile, brandFileName, Business, BusinessesService, BusinessInput, Host, LANGUAGES, OFFERINGS, Person, Portal, ROLES,
} from './businesses.service';
import { SortHeader, Sorting } from '@pta/webui-kit/sort';

const PORTALS: Portal[] = ['WWW', 'BACKOFFICE', 'WORKSPACE'];

/** A file dropped on the brand files: the brand file it is (none: left out), and what became of it. */
export interface DroppedFile {
  file: string;
  name: string | null;
  outcome: 'added' | 'replaced' | 'unknown' | 'twice' | 'failed';
  problem?: string;
}

/** The files dropped: those of a dropped folder too (and of its folders), else the files as they are. */
async function droppedFiles(data: DataTransfer): Promise<File[]> {
  // the entries are read before the first await: the browser empties the drop's data afterwards
  const entries = [...data.items].map(i => i.webkitGetAsEntry?.()).filter((e): e is FileSystemEntry => !!e);
  if (entries.length === 0) return [...data.files];
  const files: File[] = [];
  for (const entry of entries) await collect(entry, files);
  return files;
}

async function collect(entry: FileSystemEntry, into: File[]): Promise<void> {
  if (entry.isFile) {
    into.push(await new Promise<File>((ok, ko) => (entry as FileSystemFileEntry).file(ok, ko)));
  } else if (entry.isDirectory) {
    const reader = (entry as FileSystemDirectoryEntry).createReader();
    for (;;) {
      const batch = await new Promise<FileSystemEntry[]>((ok, ko) => reader.readEntries(ok, ko));
      if (batch.length === 0) break;
      for (const e of batch) await collect(e, into);
    }
  }
}

/**
 * A business: registering it (its slug, for good) or changing its name, status, currency, offer and the hosts of its
 * portals; its brand files (logo, banners, favicon, colours, wording); then who works for it, and its owners to add and
 * remove (its coaches and staff are the owners' to manage). Its sign-in follows.
 */
@Component({
  selector: 'pta-business-page',
  imports: [RouterLink, SortHeader],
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
  protected readonly owner = signal({ email: '', firstName: '', lastName: '' });
  protected readonly files = signal<BrandFile[]>([]);
  /** why the business, resp. its files, could not be read */
  protected readonly unread = signal<string | null>(null);
  protected readonly filesUnread = signal<string | null>(null);
  protected readonly upload = signal<{ name: string; file: File | null }>({ name: '', file: null });
  /** the file whose removal waits for a second click */
  protected readonly removing = signal<string | null>(null);
  /** changes the previews' address once a file changed, so that the browser shows the new one */
  private readonly version = signal(0);
  protected readonly fileNames = BRAND_FILES;
  /** a drag over the drop area */
  protected readonly dragging = signal(false);
  /** the files of the last drop, each with what became of it */
  protected readonly dropped = signal<DroppedFile[]>([]);
  protected readonly error = signal<string | null>(null);
  protected readonly done = signal<string | null>(null);
  protected readonly busy = signal(false);
  protected readonly offerings = OFFERINGS;
  protected readonly portals = PORTALS;
  protected readonly roles = ROLES;
  protected readonly languages = LANGUAGES;
  protected readonly langNames = LANG_NAMES as Record<string, string>;
  protected readonly t = t;
  protected readonly fileSorting = new Sorting<BrandFile>('brand-files', { name: (f) => f.name, size: (f) => f.size }, { column: 'name' });
  protected readonly sortedFiles = computed(() => this.fileSorting.sort(this.files()));
  protected readonly peopleSorting = new Sorting<Person>('people', {
    person: (p) => [p.lastName, p.firstName].filter(Boolean).join(' ') || p.email,
    roles: (p) => ROLES.findIndex((r) => p.roles.includes(r)),
  }, { column: 'person' });
  protected readonly people = computed(() => this.peopleSorting.sort(this.business()?.people ?? []));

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
      if (!id) return;
      void this.load(id);
      void this.loadFiles(id);
    });
    const registered = this.service.registered;
    this.service.registered = null;
    if (registered) this.tellSaved(registered.name, registered.ready);
  }

  protected async load(id: string) {
    this.unread.set(null);
    await this.service.one(id).then(b => this.show(b)).catch(e => this.unread.set(problemDetail(e)));
  }

  protected async loadFiles(id: string) {
    this.filesUnread.set(null);
    await this.service.files(id).then(f => this.files.set(f)).catch(e => this.filesUnread.set(problemDetail(e)));
  }

  /** Saved; when its sign-in did not follow, what to do about it. */
  private tellSaved(name: string, ready: boolean) {
    if (ready) this.done.set(t('business.saved', { name }));
    else this.error.set(t('business.savedNotReady', { name }));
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
    const { slug, ...draft } = this.draft();
    const input = { ...draft, hosts: draft.hosts.filter(h => h.host.trim()) };
    const before = this.business();
    if (before?.status === 'ACTIVE' && input.status === 'SUSPENDED' && !confirm(t('business.confirmSuspend', { name: before.name }))) return;
    await this.run(async () => {
      if (this.isNew()) {
        const made = await this.service.register(slug.trim(), input);
        // its own page says so
        this.service.registered = { name: made.name, ready: made.signIn === true };
        await this.router.navigate(['/businesses', made.id]);
        return '';
      }
      const saved = await this.service.save(slug.trim(), input);
      this.show(saved);
      this.tellSaved(saved.name, saved.signIn === true);
      return this.done() ?? '';
    });
  }

  protected setOwner(changes: Partial<{ email: string; firstName: string; lastName: string }>) {
    this.owner.update(o => ({ ...o, ...changes }));
  }

  /** What is typed in the business's form stays: only who works for it is shown anew. */
  protected async addOwner() {
    const { email, ...name } = this.owner();
    await this.run(async () => {
      const { business, told } = await this.service.addOwner(this.business()!.id, { email: email.trim(), ...name });
      this.business.set(business);
      this.owner.set({ email: '', firstName: '', lastName: '' });
      if (told === false) this.error.set(t('business.ownerNotTold', { email }));
      return told === false ? '' : t(told ? 'business.ownerInvited' : 'business.ownerKnown', { email });
    });
  }

  protected async inviteAgain(person: Person) {
    await this.run(async () => {
      await this.service.inviteAgain(this.business()!.id, person.id);
      return t('business.invitedAgain', { email: person.email ?? '' });
    });
  }

  protected async removeOwner(person: Person) {
    const b = this.business()!;
    if (b.people!.filter(p => p.roles.includes('owner')).length === 1) {
      this.done.set(null);
      this.error.set(t('refusals.LastOwner'));
      return;
    }
    if (!confirm(t('business.confirmRemoveOwner', { email: person.email ?? '', name: b.name }))) return;
    await this.run(async () => {
      this.business.set(await this.service.removeOwner(b.id, person.id));
      return t('business.ownerRemoved', { email: person.email ?? '' });
    });
  }

  /** They lost their phone. */
  protected async resetSecondFactor(person: Person) {
    const name = person.email ?? '';
    if (!confirm(t('secondFactor.confirm', { name }))) return;
    await this.run(async () => {
      const { told } = await this.service.resetSecondFactor(this.business()!.id, person.id);
      return t(told ? 'secondFactor.done' : 'secondFactor.notTold', { name });
    });
  }

  protected isPicture(f: BrandFile): boolean {
    return f.contentType.startsWith('image/');
  }

  protected preview(id: string, f: BrandFile): string {
    return `/api/businesses/${id}/files/${f.name}?v=${this.version()}`;
  }

  protected size(f: BrandFile): string {
    const kb = f.size / 1024;
    const weight = kb < 1024 ? `${kb < 10 ? kb.toFixed(1) : Math.round(kb)} KB` : `${(kb / 1024).toFixed(1)} MB`;
    return f.width && f.height ? `${weight} · ${f.width} × ${f.height}` : weight;
  }

  /** A file chosen to add: its name proposed from the file's own, when it is a brand file's. */
  protected choose(file: File | undefined) {
    const proposed = file ? file.name.toLowerCase().replace(/\.jpeg$/, '.jpg') : '';
    this.upload.update(u => ({ file: file ?? null, name: u.name || (BRAND_FILE.test(proposed) ? proposed : '') }));
  }

  protected setUploadName(name: string) {
    this.upload.update(u => ({ ...u, name: name.trim() }));
  }

  protected async add() {
    const { name, file } = this.upload();
    if (!file) return;
    if (!BRAND_FILE.test(name)) {
      this.error.set(t('brand.badName'));
      return;
    }
    if (await this.sendFile(name, file)) this.upload.set({ name: '', file: null });
  }

  protected dragOver(event: DragEvent) {
    event.preventDefault();
    if (event.dataTransfer) event.dataTransfer.dropEffect = 'copy';
    this.dragging.set(true);
  }

  protected async drop(event: DragEvent) {
    event.preventDefault();
    this.dragging.set(false);
    if (event.dataTransfer) await this.addAll(await droppedFiles(event.dataTransfer));
  }

  protected async pick(field: HTMLInputElement) {
    const files = [...(field.files ?? [])];
    field.value = '';
    await this.addAll(files);
  }

  /**
   * Saves the files dropped or chosen together, each under the brand file its name says (Logo.PNG is logo.png), in
   * place of the one of that name; the others are left out (hidden ones, as .DS_Store, unmentioned). Of two files
   * under one name, the later is kept.
   */
  protected async addAll(all: File[]) {
    const files = all.filter(f => !f.name.startsWith('.'));
    if (files.length === 0) return;
    const id = this.business()!.id;
    const existing = new Set(this.files().map(f => f.name));
    const names = files.map(f => brandFileName(f.name));
    const results: DroppedFile[] = files.map((f, i) => {
      const name = names[i];
      const outcome = !name ? 'unknown' : names.indexOf(name, i + 1) >= 0 ? 'twice' : existing.has(name) ? 'replaced' : 'added';
      return { file: f.name, name, outcome };
    });
    this.dropped.set([]);
    let saved = 0;
    await this.run(async () => {
      for (const [i, r] of results.entries()) {
        if (r.outcome !== 'added' && r.outcome !== 'replaced') continue;
        try {
          await this.service.saveFile(id, r.name!, files[i]);
          saved++;
        } catch (e) {
          results[i] = { ...r, outcome: 'failed', problem: problemDetail(e) };
        }
      }
      this.dropped.set(results);
      if (saved > 0) {
        this.files.set(await this.service.files(id));
        this.version.update(v => v + 1);
      }
      return saved > 0 ? tp('brand.dropped', saved) : '';
    });
    if (saved === 0 && !this.error()) this.error.set(t('brand.noneKnown'));
  }

  protected outcome(d: DroppedFile): string {
    return t(`brand.outcome.${d.outcome}` as Key, { problem: d.problem ?? '' });
  }

  protected async replace(name: string, field: HTMLInputElement) {
    const file = field.files?.[0];
    field.value = '';
    if (file) await this.sendFile(name, file);
  }

  /** Removes the file at the second click. */
  protected async remove(name: string) {
    if (this.removing() !== name) {
      this.removing.set(name);
      return;
    }
    const id = this.business()!.id;
    await this.run(async () => {
      await this.service.removeFile(id, name);
      this.files.set(await this.service.files(id));
      return t('brand.removed', { name });
    });
  }

  private async sendFile(name: string, file: Blob): Promise<boolean> {
    const id = this.business()!.id;
    let sent = false;
    await this.run(async () => {
      await this.service.saveFile(id, name, file);
      this.files.set(await this.service.files(id));
      this.version.update(v => v + 1);
      sent = true;
      return t('brand.saved', { name });
    });
    return sent;
  }

  protected name(p: Person): string {
    return [p.firstName, p.lastName].filter(Boolean).join(' ');
  }

  private async run(work: () => Promise<string>) {
    this.busy.set(true);
    this.removing.set(null);
    this.error.set(null);
    this.done.set(null);
    try {
      this.done.set(await work() || null);
    } catch (e) {
      this.error.set(problemDetail(e));
    } finally {
      this.busy.set(false);
    }
  }
}
