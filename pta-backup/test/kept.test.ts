import { describe, expect, it } from 'vitest';
import { backupOf, lockedUntil, nameOf, outdated } from '../src/kept.ts';

const at = (time: string) => new Date(`${time}Z`);
const of = (...times: string[]) => times.map((t) => backupOf(nameOf('pta', at(t)))!);

describe('a backup', () => {
  it('is named after its database and moment, and found again by its name', () => {
    expect(nameOf('pta', at('2026-12-29T18:17:05.123'))).toBe('pta/2026-12-29T18-17-05Z.dump.age');
    expect(backupOf('pta/2026-12-29T18-17-05Z.dump.age')).toEqual({ key: 'pta/2026-12-29T18-17-05Z.dump.age', database: 'pta', at: at('2026-12-29T18:17:05') });
  });

  it.each(['pta/notes.txt', 'pta/2026-13-45T18-17-05Z.dump.age', 'check/2026-12-29'])('is not %s', (key) => {
    expect(backupOf(key)).toBeUndefined();
  });

  it('is locked thirty days when it is the first of its day, seven otherwise', () => {
    expect(lockedUntil(at('2026-12-29T00:17:00'), of('2026-12-28T18:17:00'))).toEqual(at('2027-01-28T00:17:00'));
    expect(lockedUntil(at('2026-12-29T06:17:00'), of('2026-12-29T00:17:00'))).toEqual(at('2027-01-05T06:17:00'));
  });

  it('is outdated when its lock is over', () => {
    const backups = of('2026-11-29T00:17:00', '2026-12-20T00:17:00', '2026-12-20T06:17:00', '2026-12-29T00:17:00');
    expect(outdated(backups, at('2026-12-29T06:17:00')).map((b) => b.key)).toEqual(['pta/2026-11-29T00-17-00Z.dump.age', 'pta/2026-12-20T06-17-00Z.dump.age']);
  });
});
