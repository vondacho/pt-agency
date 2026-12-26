import { MAX_SESSIONS, repeatedDates, weekdayOf } from './repeat';

describe('repeatedDates', () => {
  // 7 January 2026 is a Wednesday
  it('repeats every week, a number of times', () => {
    expect(weekdayOf('2026-01-07')).toBe(2);
    expect(repeatedDates('2026-01-07', [2], 1, { count: 3 })).toEqual(['2026-01-07', '2026-01-14', '2026-01-21']);
  });

  it('takes several weekdays, not before the first day, every other week, until a day included', () => {
    expect(repeatedDates('2026-01-07', [4, 0], 2, { until: '2026-02-02' }))
      .toEqual(['2026-01-09', '2026-01-19', '2026-01-23', '2026-02-02']);
  });

  it('keeps the weekday over the change to summer time', () => {
    expect(repeatedDates('2026-03-25', [2], 1, { count: 2 })).toEqual(['2026-03-25', '2026-04-01']);
  });

  it('gives none while incomplete, one too many when there are too many', () => {
    expect(repeatedDates('', [2], 1, { count: 3 })).toEqual([]);
    expect(repeatedDates('2026-01-07', [], 1, { count: 3 })).toEqual([]);
    expect(repeatedDates('2026-01-07', [2], 0, { count: 3 })).toEqual([]);
    expect(repeatedDates('2026-01-07', [2], 1, { count: 0 })).toEqual([]);
    expect(repeatedDates('2026-01-07', [2], 1, { until: '' })).toEqual([]);
    expect(repeatedDates('2026-01-07', [2], 1, { until: '2026-01-01' })).toEqual([]);
    expect(repeatedDates('2026-01-07', [2], 1, { count: 5000 })).toHaveLength(MAX_SESSIONS + 1);
  });
});
