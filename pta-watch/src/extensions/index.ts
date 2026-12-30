import type { Check } from '../checks.ts';
import type { Settings } from '../settings.ts';
import { backups } from './backups.ts';

const known: Record<string, (settings: Settings) => Check> = {
  backups: (settings) => backups(settings.cluster),
};

/** What this platform has besides the rest, and wants watched: PTA_WATCH_EXTENSIONS, e.g. "backups"; none by default. */
export function extensions(names: string | undefined, settings: Settings): Check[] {
  return (names ?? '').split(/\s+/).filter(Boolean).map((name) => {
    if (!Object.hasOwn(known, name)) throw new Error(`PTA_WATCH_EXTENSIONS: ${name} is not one of ${Object.keys(known).join(', ')}`);
    return known[name](settings);
  });
}
