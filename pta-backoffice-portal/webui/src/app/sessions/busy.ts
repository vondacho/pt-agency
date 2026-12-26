import { HttpErrorResponse } from '@angular/common/http';

import { day, time } from '../api';
import { t } from '../i18n/i18n';

interface Clash {
  id: string;
  title: string;
  day: string;
  start: string;
  stop: string;
}

/** At most this many of the instructor's sessions are named. */
const NAMED = 5;

/**
 * Saves; when the instructor already leads other sessions then, says which and asks whether to save all the same.
 * Null when not: nothing is saved.
 */
export async function askingIfBusy<T>(save: (evenIfBusy: boolean) => Promise<T>): Promise<T | null> {
  try {
    return await save(false);
  } catch (e) {
    const problem = e instanceof HttpErrorResponse && e.status === 409 ? e.error as { code?: string; clashes?: Clash[] } | null : null;
    if (problem?.code !== 'InstructorBusy') throw e;
    const clashes = problem.clashes ?? [];
    const named = clashes.slice(0, NAMED).map(c => `• ${c.title}, ${day(c.day, true)}, ${time(c.start)}–${time(c.stop)}`);
    if (clashes.length > NAMED) named.push(t('assign.more', { n: clashes.length - NAMED }));
    return confirm([t('assign.busy'), ...named, '', t('assign.anyway')].join('\n')) ? save(true) : null;
  }
}
