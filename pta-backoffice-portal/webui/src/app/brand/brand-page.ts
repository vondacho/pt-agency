import { HttpErrorResponse } from '@angular/common/http';
import { Component, computed, inject, signal } from '@angular/core';

import { problemDetail } from '../api';
import { Key, LANG_NAMES, t } from '../i18n/i18n';
import {
  asBanner, asFavicon, asLogo, Brand, BrandInput, BrandService, Contact, Link, Picture, SITE_TEXTS, SiteText,
} from './brand.service';

/**
 * The business's brand, for its owner: the header's words and the main texts of its site in each of its languages, its
 * contact and links, its logo and the header's pictures (each with the part kept in view). Its portals show the
 * changes within a few minutes. The icon of its sites' browser tabs is made from the logo, in the background. Its colours stay the platform operator's.
 */
@Component({
  selector: 'pta-brand-page',
  templateUrl: './brand-page.html',
  // a file dropped beside the areas made for it: the browser would leave the page to show it
  host: { '(document:dragover)': '$event.preventDefault()', '(document:drop)': '$event.preventDefault()' },
})
export class BrandPage {
  private readonly service = inject(BrandService);

  protected readonly brand = signal<Brand | null>(null);
  protected readonly draft = signal<BrandInput | null>(null);
  /** the language whose words are edited */
  protected readonly lang = signal('');
  protected readonly loadError = signal<string | null>(null);
  protected readonly error = signal<string | null>(null);
  protected readonly done = signal<string | null>(null);
  protected readonly busy = signal(false);
  /** the panel files are being dragged over */
  protected readonly dragging = signal<'logo' | 'banners' | null>(null);
  /** the picture whose removal waits for a second click */
  protected readonly removing = signal<string | null>(null);
  /** the logo's changes so far: an icon drawn from a former one is not kept */
  private logos = 0;
  /** changes the pictures' address once one changed, so that the browser shows the new one */
  private readonly version = signal(0);
  protected readonly siteTexts = SITE_TEXTS;
  protected readonly langNames = LANG_NAMES as Record<string, string>;
  protected readonly t = t;

  protected readonly full = computed(() => {
    const b = this.brand();
    return !!b && b.banners.length >= b.maxBanners;
  });

  constructor() {
    this.service.get().then(b => {
      this.show(b, true);
      // a logo given before icons were made from it, or by the operator
      if (b.logo && !b.favicon) void this.drawFavicon();
    }).catch(e => this.loadError.set(problemDetail(e)));
  }

  /** Shows the brand saved; the words being edited stay unless {@code fresh}. */
  private show(b: Brand, fresh: boolean) {
    this.brand.set(b);
    const positions = Object.fromEntries(b.banners.map(p => [p.name, p.position ?? '']));
    if (fresh || !this.draft()) {
      this.draft.set({
        tagline: { ...b.tagline }, subline: { ...b.subline }, contact: { ...b.contact },
        links: b.links.map(l => ({ ...l })), bannerSeconds: b.bannerSeconds ?? null, positions,
        texts: Object.fromEntries(b.languages.map(l => [l, { ...(b.texts[l] ?? {}) }])),
      });
    } else {
      // the pictures changed: their positions are the saved ones
      this.draft.update(d => d && { ...d, positions });
    }
    if (!b.languages.includes(this.lang())) this.lang.set(b.defaultLanguage);
  }

  protected textLabel(key: SiteText): string {
    return t(`brand.texts.${key.replace('.', '_')}` as Key);
  }

  protected setLine(field: 'tagline' | 'subline', value: string) {
    this.draft.update(d => d && { ...d, [field]: { ...d[field], [this.lang()]: value } });
  }

  protected setText(key: SiteText, value: string) {
    this.draft.update(d => d && { ...d, texts: { ...d.texts, [this.lang()]: { ...d.texts[this.lang()], [key]: value } } });
  }

  protected setContact(field: keyof Contact, value: string) {
    this.draft.update(d => d && { ...d, contact: { ...d.contact, [field]: value } });
  }

  protected setLink(i: number, field: keyof Link, value: string) {
    this.draft.update(d => d && { ...d, links: d.links.map((l, j) => (j === i ? { ...l, [field]: value } : l)) });
  }

  protected addLink() {
    this.draft.update(d => d && { ...d, links: [...d.links, { label: '', url: 'https://' }] });
  }

  protected removeLink(i: number) {
    this.draft.update(d => d && { ...d, links: d.links.filter((_, j) => j !== i) });
  }

  protected setSeconds(value: string) {
    this.draft.update(d => d && { ...d, bannerSeconds: value === '' ? null : Number(value) });
  }

  /** The part of the picture kept in view, saved at once: where it is clicked, in percent of its width and height. */
  protected async aim(name: string, event: MouseEvent) {
    const box = (event.currentTarget as HTMLElement).getBoundingClientRect();
    if (box.width === 0 || box.height === 0) return;
    const pct = (v: number) => Math.min(100, Math.max(0, Math.round(v * 100)));
    const position = `${pct((event.clientX - box.left) / box.width)}% ${pct((event.clientY - box.top) / box.height)}%`;
    this.draft.update(d => d && { ...d, positions: { ...d.positions, [name]: position } });
    await this.run(async () => {
      this.show(await this.service.save({ positions: { [name]: position } }), false);
      return t('brand.inViewSaved', { position });
    });
  }

  protected position(name: string): string {
    return this.draft()?.positions[name] || '50% 50%';
  }

  /** The marker of the part kept in view, over the picture. */
  protected marker(name: string): { left: string; top: string } {
    const [left, top] = this.position(name).split(' ');
    return { left, top };
  }

  protected picture(p: Picture): string {
    return this.service.pictureUrl(p.name, this.version());
  }

  protected size(p: Picture): string {
    const kb = p.size / 1024;
    const weight = kb < 1024 ? `${Math.max(1, Math.round(kb))} KB` : `${(kb / 1024).toFixed(1)} MB`;
    return p.width && p.height ? `${p.width} × ${p.height} · ${weight}` : weight;
  }

  protected async save() {
    const d = this.draft();
    if (!d) return;
    const { positions: _, ...words } = d;
    await this.run(async () => {
      this.show(await this.service.save(words), true);
      return t('brand.saved');
    });
  }

  protected async chooseLogo(field: HTMLInputElement) {
    const file = field.files?.[0];
    field.value = '';
    if (file) await this.saveLogo(file);
  }

  private async saveLogo(file: File) {
    await this.run(async () => {
      this.pictured(await this.service.saveLogo(await asLogo(file)));
      this.logos++;
      void this.drawFavicon();
      return t('brand.logoSaved');
    });
  }

  /** The browser tab's icon, from the logo saved: in the background; left for the page's next visit when it fails. */
  private async drawFavicon() {
    const logo = this.brand()?.logo;
    if (!logo) return;
    const drawn = this.logos;
    try {
      const icon = await asFavicon(await this.service.picture(logo.name, this.version()));
      if (drawn !== this.logos) return;
      const saved = await this.service.saveFavicon(icon);
      if (drawn !== this.logos) return;
      this.version.update(v => v + 1);
      this.brand.update(b => b && { ...b, favicon: saved.favicon });
    } catch (failure) {
      console.warn('No icon made from the logo', failure);
    }
  }

  protected async removeLogo() {
    if (this.removing() !== 'logo') {
      this.removing.set('logo');
      return;
    }
    await this.run(async () => {
      this.logos++;
      this.pictured(await this.service.removeLogo());
      return t('brand.logoRemoved');
    });
  }

  /** Header pictures more, chosen or dropped, after the others; as many as there is room for. */
  protected async addBanners(files: File[]) {
    if (files.length === 0) return;
    const pictures = files.filter(f => f.type.startsWith('image/'));
    if (pictures.length === 0) {
      this.notPicture();
      return;
    }
    await this.run(async () => {
      let added = 0;
      for (const file of pictures) {
        const b = this.brand();
        if (b && b.banners.length >= b.maxBanners) break;
        this.pictured(await this.service.addBanner(await asBanner(file)));
        added++;
      }
      return added < pictures.length
        ? t('brand.bannersFull', { n: added, max: this.brand()!.maxBanners })
        : t('brand.bannersAdded', { n: added });
    });
  }

  protected async pick(field: HTMLInputElement) {
    const files = [...(field.files ?? [])];
    field.value = '';
    await this.addBanners(files);
  }

  protected dragOver(event: DragEvent, panel: 'logo' | 'banners') {
    event.preventDefault();
    if (!this.busy()) this.dragging.set(panel);
  }

  /** Pictures dropped anywhere on a panel: the logo (the first of them), or header pictures more. */
  protected async drop(event: DragEvent, panel: 'logo' | 'banners') {
    event.preventDefault();
    this.dragging.set(null);
    const files = [...(event.dataTransfer?.files ?? [])];
    if (this.busy() || files.length === 0) return;
    if (panel === 'banners') {
      await this.addBanners(files);
      return;
    }
    const logo = files.find(f => f.type.startsWith('image/'));
    if (logo) await this.saveLogo(logo);
    else this.notPicture();
  }

  private notPicture() {
    this.done.set(null);
    this.error.set(t('brand.unreadable'));
  }

  protected async replaceBanner(name: string, field: HTMLInputElement) {
    const file = field.files?.[0];
    field.value = '';
    if (!file) return;
    await this.run(async () => {
      this.pictured(await this.service.replaceBanner(name, await asBanner(file)));
      return t('brand.bannerReplaced');
    });
  }

  protected async removeBanner(name: string) {
    if (this.removing() !== name) {
      this.removing.set(name);
      return;
    }
    await this.run(async () => {
      this.pictured(await this.service.removeBanner(name));
      return t('brand.bannerRemoved');
    });
  }

  /** A picture changed: the brand as saved, the words being edited kept. */
  private pictured(b: Brand) {
    this.version.update(v => v + 1);
    this.show(b, false);
  }

  private async run(work: () => Promise<string>) {
    this.busy.set(true);
    this.removing.set(null);
    this.error.set(null);
    this.done.set(null);
    try {
      this.done.set(await work());
    } catch (e) {
      // a failure that is not the back office's: the browser could not read the picture
      this.error.set(e instanceof HttpErrorResponse ? problemDetail(e) : t('brand.unreadable'));
    } finally {
      this.busy.set(false);
    }
  }
}
