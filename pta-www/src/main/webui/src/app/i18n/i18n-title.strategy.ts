import { effect, inject, Injectable } from '@angular/core';
import { Title } from '@angular/platform-browser';
import { RouterStateSnapshot, TitleStrategy } from '@angular/router';

import { brand as currentBrand } from '../brand/brand';
import { Key, t } from './i18n';

/** Route titles are message keys: the page title is "<title> · <brand>", in the current language, kept up to date. */
@Injectable()
export class I18nTitleStrategy extends TitleStrategy {
  private readonly title = inject(Title);
  private key: Key | undefined;

  constructor() {
    super();
    effect(() => this.apply());
  }

  override updateTitle(snapshot: RouterStateSnapshot): void {
    this.key = this.buildTitle(snapshot) as Key | undefined;
    this.apply();
  }

  private apply(): void {
    const brand = currentBrand().name;
    if (!this.key) return;
    const page = t(this.key);
    this.title.setTitle(page === brand ? brand : `${page} · ${brand}`);
  }
}
