import { httpResource } from '@angular/common/http';
import { computed, Injectable } from '@angular/core';

export interface Me {
  name: string;
  staff: boolean;
}

/**
 * Who is signed in. The whole back office is behind sign-in (the server redirects to the identity provider); the
 * session lives in an HttpOnly cookie, tokens never reach the browser. Sign-out is a full-page navigation to /logout.
 */
@Injectable({ providedIn: 'root' })
export class AuthService {
  private readonly meResource = httpResource<Me>(() => '/api/me');

  readonly me = computed(() => (this.meResource.hasValue() ? this.meResource.value() : null));
  readonly loaded = computed(() => !this.meResource.isLoading());
  readonly staff = computed(() => this.me()?.staff === true);
}
