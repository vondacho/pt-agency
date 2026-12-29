import { HttpClient } from '@angular/common/http';
import { effect, inject, Injectable } from '@angular/core';

import { AuthService } from '../auth/auth.service';
import { lang } from './i18n';

const KEY = 'pta-lang-told';

/**
 * Tells the business which language the signed-in client uses here: its e-mails to them are in it. Once per visit, and
 * whenever they change it. A failure is not worth a word: the next visit tells it.
 */
@Injectable({ providedIn: 'root' })
export class LanguageTold {
  private readonly auth = inject(AuthService);
  private readonly http = inject(HttpClient);

  constructor() {
    effect(() => {
      if (!this.auth.loaded()) return;
      // someone else may sign in later, in the same tab
      if (!this.auth.me().linked) return forget();
      const language = lang();
      if (told() === language) return;
      this.http.put('/api/me/language', { language }).subscribe({ next: () => keep(language), error: () => undefined });
    });
  }
}

function told(): string | null {
  try {
    return sessionStorage.getItem(KEY);
  } catch {
    return null; // no storage
  }
}

function keep(language: string): void {
  try {
    sessionStorage.setItem(KEY, language);
  } catch {
    // no storage: told again on the next page load
  }
}

function forget(): void {
  try {
    sessionStorage.removeItem(KEY);
  } catch {
    // no storage
  }
}
