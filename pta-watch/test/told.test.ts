import { readFileSync } from 'node:fs';
import { describe, expect, it } from 'vitest';
import { triedFor } from '../src/checks.ts';
import { extensions } from '../src/extensions/index.ts';
import { settings } from '../src/settings.ts';
import { type Finding, Told } from '../src/told.ts';
import { lasted, Watcher } from '../src/watcher.ts';
import { type Message, Way } from '../src/ways.ts';

const MINUTE = 60_000;
const at = (minutes: number) => new Date(Date.parse('2027-01-06T10:00:00Z') + minutes * MINUTE);
const wrong = (more: Partial<Finding> = {}): Finding => ({ what: 'x is not ready', todo: 'look', after: 5 * MINUTE, ...more });
const counts = (n: ReturnType<Told['look']>) => [n.begun.length, n.lasting.length, n.over.length];

describe('what the operator knows', () => {
  it('counts anew after a moment of rest', () => {
    const told = new Told();
    for (const m of [0, 4]) expect(counts(told.look(at(m), [{ check: 'pods', findings: [wrong()] }]))).toEqual([0, 0, 0]);
    expect(counts(told.look(at(5), [{ check: 'pods', findings: [] }]))).toEqual([0, 0, 0]);
    expect(counts(told.look(at(6), [{ check: 'pods', findings: [wrong()] }]))).toEqual([0, 0, 0]);
    expect(counts(told.look(at(11), [{ check: 'pods', findings: [wrong()] }]))).toEqual([1, 0, 0]);
  });

  it('is over when the check says it began a moment ago', () => {
    const told = new Told();
    const known = (since: number) => [{ check: 'x', findings: [wrong({ after: 420 * MINUTE, since: at(since) })] }];
    expect(counts(told.look(at(0), known(-430)))).toEqual([1, 0, 0]);
    expect(counts(told.look(at(1), known(0)))).toEqual([0, 0, 1]);
    expect(counts(told.look(at(2), known(0)))).toEqual([0, 0, 0]);
  });

  it('tells at once what is older than the watcher itself', () => {
    expect(counts(new Told().look(at(0), [{ check: 'database', findings: [wrong({ atLeastSince: at(-6) })] }]))).toEqual([1, 0, 0]);
  });

  it('keeps what it knows while a check cannot look, then says that both are over', () => {
    const told = new Told();
    told.look(at(0), [{ check: 'pods', findings: [wrong()] }]);
    told.look(at(5), [{ check: 'pods', findings: [wrong()] }]);
    told.look(at(6), [{ check: 'pods', findings: [], silent: 'the cluster' }]);
    expect(counts(told.look(at(11), [{ check: 'pods', findings: [], silent: 'the cluster' }]))).toEqual([1, 0, 0]);
    expect(told.open()).toHaveLength(2);
    expect(counts(told.look(at(12), [{ check: 'pods', findings: [] }]))).toEqual([0, 0, 2]);
  });
});

it('says how long, in words', () => {
  expect([1, 119, 120, 47 * 60, 72 * 60].map((m) => lasted({ since: at(0) }, at(m)))).toEqual(['1 minute', '119 minutes', '2 hours', '47 hours', '3 days']);
});

describe('what pta-invoicing and pta-booking write, which the watcher reads', () => {
  const root = new URL('../../', import.meta.url);
  const java = (path: string) => readFileSync(new URL(`pta-invoicing/src/main/java/ch/obya/pta/invoicing/${path}`, root), 'utf8');

  it('knows how often a refund is tried', () => {
    const order = java('domain/Order.java');
    expect(order).toContain('MAX_ATTEMPTS = 10;');
    expect(order).toContain('Math.min(60, 1L << Math.min(6, attempts - MAX_ATTEMPTS + 1))');
    expect([0, 1, 10, 11, 15, 16, 17].map((n) => triedFor(n) / MINUTE)).toEqual([0, 1, 10, 12, 72, 132, 192]);
  });

  it('names the fields of an order as they are kept', () => {
    const document = java('infrastructure/data/postgresql/OrderDocument.java');
    for (const field of ['boolean refunding;', 'boolean setAside;', 'int attempts;', 'Status status;']) expect(document).toContain(field);
  });
});

it('refuses an ntfy name one could guess, and says what is missing', () => {
  expect(() => settings({ PTA_NTFY_TOPIC: 'operhythm' })).toThrow('hard to guess');
  expect(() => settings({})).toThrow('PTA_NTFY_TOPIC is missing');
});

it('watches an extension like the rest: told of, silent when it does not answer, with its line in the week', async () => {
  let now = at(0), silent = false;
  const told: Message[] = [], mailed: Message[] = [];
  const extension = {
    name: 'ovens', of: 'the oven',
    look: async () => { if (silent) throw new Error('no'); return [wrong({ what: 'the oven is cold', after: 0 })]; },
    week: (date: (d: Date) => string) => `The oven was lit on ${date(at(0))}.`,
  };
  const watch = new Watcher([extension], { mail: new Way('e-mail', async (m) => { mailed.push(m); }), phone: new Way('notification', async (m) => { told.push(m); }) },
    { playbook: 'the playbook', timeZone: 'UTC' }, () => now, () => {});
  await watch.look();
  expect(told[0].title).toBe('Operhythm: The oven is cold');
  silent = true;
  for (const m of [1, 6]) { now = at(m); await watch.look(); }
  expect(told[1].title).toBe('Operhythm: The oven does not answer the watcher');
  now = at(5 * 24 * 60);
  await watch.look();
  expect(mailed.at(-1)!.text).toContain('The oven was lit on Wednesday 6 January at 10:00.');
});

it('watches the backups only when told to, and refuses a word it does not know', () => {
  const watched = (value?: string) => extensions({ PTA_WATCH_BACKUPS: value }, { cluster: {} } as never).map((check) => check.name);
  expect([undefined, '', 'false', 'true'].map(watched)).toEqual([[], [], [], ['backups']]);
  expect(() => watched('yes')).toThrow('PTA_WATCH_BACKUPS is true or false, not yes');
});
