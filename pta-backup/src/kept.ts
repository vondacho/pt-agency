/** What a backup is called, and how long it is kept: all of the last seven days, then the first of each day (UTC). */
const DAY = 24 * 3600 * 1000;
export const DAYS_ALL = 7;
export const DAYS_FIRST = 30;

export interface Backup {
  key: string;
  database: string;
  at: Date;
}

/** pta/2026-12-29T18-17-05Z.dump.age */
export function nameOf(database: string, at: Date): string {
  return `${database}/${at.toISOString().slice(0, 19).replaceAll(':', '-')}Z.dump.age`;
}

/** What is not a backup's name is not one. */
export function backupOf(key: string): Backup | undefined {
  const [, database, day, h, m, s] = /^([a-z][a-z0-9_]*)\/(\d{4}-\d\d-\d\d)T(\d\d)-(\d\d)-(\d\d)Z\.dump\.age$/.exec(key) ?? [];
  const at = new Date(`${day}T${h}:${m}:${s}Z`);
  return Number.isNaN(at.getTime()) ? undefined : { key, database, at };
}

const dayOf = (at: Date) => at.toISOString().slice(0, 10);

/** Until when nobody may delete a backup made at this moment, those of its database already there. */
export function lockedUntil(at: Date, others: Backup[]): Date {
  const first = !others.some((b) => dayOf(b.at) === dayOf(at) && b.at < at);
  return new Date(at.getTime() + (first ? DAYS_FIRST : DAYS_ALL) * DAY);
}

/** Those of one database whose time is over. */
export function outdated(backups: Backup[], now: Date): Backup[] {
  return backups.filter((b) => lockedUntil(b.at, backups) <= now);
}
