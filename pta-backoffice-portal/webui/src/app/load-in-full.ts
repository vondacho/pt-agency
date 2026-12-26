import { DOCUMENT, inject } from '@angular/core';
import { NavigationError, Router } from '@angular/router';

/**
 * A page that cannot be fetched is loaded in full: a tab left open during a deployment asks for files that are gone, the
 * server's index names the new ones. Not on the tab's first page: it was just loaded, loading it again would not end.
 */
export function loadInFull(failure: NavigationError): void {
  if (inject(Router).navigated) inject(DOCUMENT).location.assign(failure.url);
}
