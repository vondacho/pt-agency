import { httpResource } from '@angular/common/http';
import { computed, Injectable } from '@angular/core';

export interface Me {
  name: string;
  staff: boolean;
  /** the business's owner: may set up its payments */
  owner?: boolean;
  /** the business whose back office this is */
  business?: { id: string; name: string; currency?: string | null };
  /** the languages the back office speaks for the business, in the order of the switch */
  languages?: string[];
  defaultLanguage?: string;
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
  readonly owner = computed(() => this.me()?.owner === true);
  /** the business's name, until known the platform's */
  readonly business = computed(() => this.me()?.business?.name ?? 'PT Agency');
  /** the business's currency (ISO), CHF until known */
  readonly currency = computed(() => this.me()?.business?.currency ?? 'CHF');
  /** its initials, for the logo */
  readonly initials = computed(() =>
    this.business()
      .split(/\s+/)
      .filter((word) => word.length > 0)
      .slice(0, 2)
      .map((word) => word[0].toUpperCase())
      .join(''),
  );
}
