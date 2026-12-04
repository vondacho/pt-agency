import { httpResource } from '@angular/common/http';
import { computed, Injectable } from '@angular/core';

export interface Me {
  name: string;
  /** the platform's operator: may use the console */
  operator: boolean;
  /** the languages the console speaks, in the order of the switch */
  languages?: string[];
  defaultLanguage?: string;
}

/**
 * Who is signed in. The whole console is behind sign-in (the server redirects to the identity provider); the session
 * lives in an HttpOnly cookie, tokens never reach the browser. Sign-out is a full-page navigation to /logout.
 */
@Injectable({ providedIn: 'root' })
export class AuthService {
  private readonly meResource = httpResource<Me>(() => '/api/me');

  readonly me = computed(() => (this.meResource.hasValue() ? this.meResource.value() : null));
  readonly loaded = computed(() => !this.meResource.isLoading());
  readonly operator = computed(() => this.me()?.operator === true);
}
