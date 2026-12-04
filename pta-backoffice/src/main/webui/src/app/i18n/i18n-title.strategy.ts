import { effect, inject, Injectable } from '@angular/core';
import { Title } from '@angular/platform-browser';
import { RouterStateSnapshot, TitleStrategy } from '@angular/router';

import { AuthService } from '../auth/auth.service';
import { Key, t } from './i18n';

/** Route titles are message keys: the page title is "<title> · <business>", in the current language, kept up to date. */
@Injectable()
export class I18nTitleStrategy extends TitleStrategy {
  private readonly title = inject(Title);
  private readonly auth = inject(AuthService);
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
    const business = this.auth.business();
    this.title.setTitle(this.key ? `${t(this.key)} · ${business}` : t('app.title', { business }));
  }
}
