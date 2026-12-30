import type { Check } from '../checks.ts';
import type { Settings } from '../settings.ts';
import { backups } from './backups.ts';

/** What not every platform has, each with its own switch, off by default: the backups, PTA_WATCH_BACKUPS. */
export function extensions(env: Record<string, string | undefined>, settings: Settings): Check[] {
  return on(env, 'PTA_WATCH_BACKUPS') ? [backups(settings.cluster)] : [];
}

/** A word misspelt is refused: it would silently leave something unwatched. */
function on(env: Record<string, string | undefined>, name: string): boolean {
  const value = env[name]?.trim() || 'false';
  if (value !== 'true' && value !== 'false') throw new Error(`${name} is true or false, not ${value}`);
  return value === 'true';
}
