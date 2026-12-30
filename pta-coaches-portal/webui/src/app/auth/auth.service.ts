import { httpResource } from '@angular/common/http';
import { computed, Injectable } from '@angular/core';

export interface Me {
  name: string;
  /** has the coach role */
  coach: boolean;
  /** not a coach here, but of another business */
  coachElsewhere?: boolean;
  /** the business whose workspace this is */
  business?: { id: string; name: string; offerings?: string[] | null };
  /** the coach as an instructor of this business; absent when they do not coach for it */
  instructor?: { id: string; name: string } | null;
  /** the languages the workspace speaks for the business, in the order of the switch */
  languages?: string[];
  defaultLanguage?: string;
}

/**
 * Who is signed in. The whole workspace is behind sign-in (the server redirects to the identity provider); the session
 * lives in an HttpOnly cookie, tokens never reach the browser. Sign-out is a full-page navigation to /logout.
 */
@Injectable({ providedIn: 'root' })
export class AuthService {
  private readonly meResource = httpResource<Me>(() => '/api/me');

  readonly me = computed(() => (this.meResource.hasValue() ? this.meResource.value() : null));
  readonly loaded = computed(() => !this.meResource.isLoading());
  /** who is signed in could not be read: not to be taken for someone without access */
  readonly unavailable = computed(() => this.meResource.error() !== undefined);
  readonly coach = computed(() => this.me()?.coach === true);
  /** the signed-in coach in this business, if they coach for it */
  readonly instructor = computed(() => (this.coach() ? this.me()?.instructor ?? null : null));
  /** the business takes appointments (not known: as if it did) */
  readonly appointments = computed(() => {
    const offerings = this.me()?.business?.offerings;
    return !offerings || offerings.includes('APPOINTMENTS');
  });
  /** the business's name, until known the platform's */
  readonly business = computed(() => this.me()?.business?.name ?? 'Operhythm');
  /** its initials, for the logo */
  readonly initials = computed(() =>
    this.business()
      .split(/\s+/)
      .filter((word) => word.length > 0)
      .slice(0, 2)
      .map((word) => word[0].toUpperCase())
      .join(''),
  );

  /** Asks again who is signed in. */
  tryAgain(): void {
    this.meResource.reload();
  }
}
