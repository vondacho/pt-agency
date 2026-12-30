import { After, AfterAll, Before, BeforeAll, Given, setDefaultTimeout, Then, When } from '@cucumber/cucumber';
import assert from 'node:assert/strict';
import { createServer } from 'node:https';
import { mkdtempSync, readFileSync } from 'node:fs';
import { execFileSync } from 'node:child_process';
import type { AddressInfo } from 'node:net';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { Platform, SERVICES } from './platform.ts';

setDefaultTimeout(60_000);
const MINUTE = 60_000, HOUR = 60 * MINUTE, DAY = 24 * HOUR;
const p = new Platform();
BeforeAll({ timeout: 180_000 }, () => p.start());
AfterAll(() => p.stop());
let expected = '';
let checked: { code: number; said: string } | undefined;
Before(() => { expected = ''; checked = undefined; return p.reset(); });

function time(said: string): number {
  const [, count, unit] = /^(\d+) (minute|hour|day)s?$/.exec(said)!;
  return Number(count) * { minute: MINUTE, hour: HOUR, day: DAY }[unit as 'day'];
}

/** What goes wrong, and what the operator then reads. */
const wrongs: Record<string, [() => unknown, string]> = {
  'a service or a portal is not ready': [() => p.ready.set('pta-invoicing', false), 'pta-invoicing is not ready'],
  'every service and portal is not ready': [() => SERVICES.forEach((s) => p.ready.set(s, false)), 'is not ready'],
  'no backup has succeeded': [() => { p.backupsSucceed = false; p.lastBackup = p.now; }, 'no backup has succeeded'],
  'the backups\' job is not there': [() => { p.lastBackup = undefined; }, 'the backups\' job is gone'],
  'events wait, or cannot be applied': [() => { p.waiting = 1; }, 'events wait for pta-customer'],
  'pta-booking cannot send its events': [() => p.eventWaits(), 'pta-booking cannot send its events'],
  'a payment to be given back is not': [() => p.refundWaits(1), 'a payment to be given back is not'],
  'the mailbox refuses the platform\'s sign-in': [() => p.down.add('mailbox'), 'the mailbox refuses the platform\'s sign-in'],
  'everything is wrong': [async () => {
    SERVICES.forEach((s) => p.ready.set(s, false));
    p.waiting = 3;
    await p.eventWaits(); await p.refundWaits(40);
  }, 'is not ready'],
};

When('a service keeps restarting for 3 restarts within an hour', async () => {
  expected = 'pta-booking keeps restarting';
  for (let i = 1; i <= 3; i++) {
    assert.deepEqual(p.notes, [], 'told before the third');
    p.restarts++;
    await p.pass(15 * MINUTE);
  }
});

When(new RegExp(`^(${Object.keys(wrongs).join('|')}) for (\\d+ \\w+)$`), async (what: string, long: string) => {
  const [goWrong, says] = wrongs[what];
  expected = says;
  await goWrong();
  const all = time(long);
  // seen a minute later; one minute short of it, nobody is told yet
  await p.pass(MINUTE);
  if (all > HOUR) await p.pass(all - 20 * MINUTE, (all - 20 * MINUTE) / 20);
  await p.pass(all > HOUR ? 18 * MINUTE : all - 2 * MINUTE);
  if (what !== 'everything is wrong' && !p.down.has('ntfy')) assert.deepEqual(p.notes, [], 'told too early');
  // the mailbox is only tried every ten minutes
  await p.pass(what.startsWith('the mailbox') ? 11 * MINUTE : 2 * MINUTE);
});

When(/^(the cluster|NATS|the database) does not answer the watcher for 5 minutes$/, async (what: string) => {
  expected = `${what} does not answer`;
  if (what === 'the database') {
    await p.sql.query('alter role watch nologin');
  } else p.down.add(what === 'NATS' ? 'nats' : 'cluster');
  await p.pass(6 * MINUTE);
});
After(async () => { await p.sql.query('alter role watch login'); });

Then('the operator gets an e-mail and a notification saying so, and what to do', () => {
  assert.equal(p.notes.length, 1, `notifications: ${JSON.stringify(p.notes)}`);
  const texts = [p.notes[0].title + p.notes[0].message];
  if (expected.startsWith('the mailbox')) p.down.delete('mailbox');
  else { assert.equal(p.mails.length, 1); assert.equal(p.mails[0].to, 'operator@operhythm.test'); texts.push(p.mails[0].text); }
  for (const text of texts) {
    assert.ok(text.toLowerCase().includes(expected.toLowerCase()), text);
    assert.match(text, /What to do: \w+/);
    assert.match(text, /PLAYBOOK\.md#14-an-alert-came/);
  }
});

When('a new version replaces the former one without interruption', async () => {
  p.replaced = true;
  await p.pass(10 * MINUTE);
  p.replaced = false;
  await p.pass(10 * MINUTE);
});
Then('nobody is told', () => { assert.deepEqual([p.notes, p.mails], [[], []]); });

Given('the operator was told that pta-invoicing is not ready', async () => {
  p.ready.set('pta-invoicing', false);
  await p.pass(6 * MINUTE);
  assert.equal(p.notes.length, 1);
  assert.match(p.notes[0].message, /pta-invoicing is not ready/i);
});
When('it still is not', () => p.pass(3 * DAY - HOUR, HOUR));
Then('they are told again once a day, not every minute', () => {
  assert.equal(p.notes.length, 3);
  assert.match(p.notes[2].message, /still.*pta-invoicing is not ready/is);
  assert.equal(p.mails.length, 3);
});
When('it is ready again', async () => { p.ready.set('pta-invoicing', true); await p.pass(2 * MINUTE); });
Then('they are told that it is over, and how long it lasted', () => {
  assert.equal(p.notes.length, 2);
  assert.equal(p.mails.length, 2);
  assert.match(p.notes[1].message, /over: pta-invoicing is not ready.*lasted 6 minutes/is);
});
Then('nobody is told that it is over', () => { for (const n of [...p.notes, ...p.mails]) assert.doesNotMatch(JSON.stringify(n), /over:/i); });
Then('the operator gets one notification, which names them all', () => {
  assert.equal(p.notes.length, 1);
  for (const s of SERVICES) assert.ok(p.notes[0].message.includes(s.split('/')[0]), s);
});

Given('e-mails cannot leave', () => { p.down.add('mailbox'); });
Given('neither e-mails nor notifications can leave', () => { p.down.add('mailbox').add('ntfy'); });
Then('the notification reaches the phone all the same', () => {
  assert.equal(p.notes.length, 1);
  assert.equal(p.mails.length, 0);
});
Then('the e-mail comes once the mailbox works again', async () => {
  p.down.delete('mailbox');
  await p.pass(2 * MINUTE);
  assert.equal(p.mails.length, 1);
  assert.match(p.mails[0].text, /pta-invoicing is not ready/i);
});

Then('an alert never holds a client\'s name, address or booking', async () => {
  assert.ok(p.notes.length > 1 && p.mails.length > 1);
  for (const told of [...p.notes, ...p.mails]) assert.doesNotMatch(JSON.stringify(told), /nina|keller|example\.com|c-77|0d3b/i);
  // nor could the watcher read more than these two tables, or change them
  await p.sql.query('set role watch');
  try {
    for (const no of ['select * from booking.session', 'select message from booking.outbox', 'select * from invoicing.merchant', 'delete from booking.outbox', 'update invoicing.orders set data = data']) {
      await assert.rejects(p.sql.query(no), /permission denied/, no);
    }
  } finally { await p.sql.query('reset role'); }
});

When('the sites do not answer from the outside', async () => {
  for (const all of ['site', 'alive', 'cluster', 'nats']) p.down.add(all);
  checked = await p.outside();
});
Then('the operator\'s phone rings, although the cluster can say nothing', () => {
  assert.equal(checked!.code, 1, checked!.said);
  assert.equal(p.notes.length, 1);
  assert.match(p.notes[0].message, /127\.0\.0\.1:\d+\/ does not answer/);
});
Then('it rings once, not at every check', async () => {
  p.now += 15 * MINUTE;
  assert.equal((await p.outside()).code, 1);
  assert.equal(p.notes.length, 1);
});
Then('they are told when the sites answer again', async () => {
  p.down.clear();
  p.now += 15 * MINUTE;
  await p.watcher.look();
  assert.equal((await p.outside()).code, 0);
  assert.equal(p.notes.length, 2);
  assert.match(p.notes[1].message, /answers? again/);
});
When('a site does not answer once, then does', async () => { p.stumbles = 1; checked = await p.outside(); assert.equal(checked.code, 0, checked.said); });

When('it has not looked for 10 minutes', () => { p.now += 11 * MINUTE; });
Then('the check from the outside fails, and says so', async () => {
  checked = await p.outside();
  assert.equal(checked.code, 1, checked.said);
  assert.match(checked.said, /pta-watch\/alive does not answer as it should \(503\)/);
});

When('one of the addresses\' certificates ends in less than 14 days', async () => {
  const dir = mkdtempSync(join(tmpdir(), 'pta-watch-'));
  execFileSync('openssl', ['req', '-x509', '-newkey', 'rsa:2048', '-nodes', '-days', '10', '-subj', '/CN=localhost', '-addext', 'subjectAltName=DNS:localhost',
    '-keyout', `${dir}/key`, '-out', `${dir}/cert`], { stdio: 'ignore' });
  const site = createServer({ key: readFileSync(`${dir}/key`), cert: readFileSync(`${dir}/cert`) }, (_q, r) => r.end('a page'));
  await new Promise<void>((done) => site.listen(0, done));
  try {
    checked = await p.outside({ PTA_WATCH_ADDRESSES: `https://localhost:${(site.address() as AddressInfo).port}/`, NODE_EXTRA_CA_CERTS: `${dir}/cert` });
  } finally { site.close(); site.closeAllConnections(); }
});
Then('the operator is told', () => {
  assert.equal(p.notes.length, 1, checked?.said);
  assert.match(p.notes[0].message, /certificate of localhost:\d+ ends on \d{4}-\d\d-\d\d/);
});

When('a week has passed', async () => {
  p.ready.set('pta-booking', false);
  await p.pass(10 * MINUTE);
  p.ready.set('pta-booking', true);
  await p.pass(2 * MINUTE);
  p.notes = []; p.mails = [];
  await p.pass(7 * DAY, 2 * HOUR);
});
Then('the operator gets one e-mail: since when it watched, and what was wrong meanwhile', () => {
  assert.equal(p.mails.length, 1);
  assert.equal(p.notes.length, 0);
  assert.match(p.mails[0].text, /Watched since Wed.* 6 January/);
  assert.match(p.mails[0].text, /pta-booking is not ready.*10 minutes/is);
});

Given('the backups are watched too', () => { p.backupsWatched = 'true'; p.restartWatcher(); return p.pass(2 * MINUTE); });
Given('the backups are not watched', () => { p.backupsWatched = 'false'; p.restartWatcher(); });
Given('the operator was told that no backup had succeeded', async () => {
  p.backupsSucceed = false;
  await p.pass(7 * HOUR, 20 * MINUTE);
  assert.equal(p.notes.length, 1);
  assert.match(p.notes[0].message, /no backup has succeeded/i);
});
When('a backup succeeds', async () => { p.lastBackup = p.now; await p.pass(2 * MINUTE); });
Then('they are told that the backups succeed again', () => {
  assert.equal(p.notes.length, 2);
  assert.match(p.notes[1].message, /over: no backup has succeeded/i);
});
Then('the weekly e-mail also says how many backups were made, and when the last one was', () => {
  assert.equal(p.mails.length, 1);
  // from Wednesday at 15:00 to Monday at 3:00, every six hours
  assert.match(p.mails[0].text, /19 backups succeeded/);
  assert.match(p.mails[0].text, /the last one on Mon.* 11 January/i);
});
When('no backup succeeds for 2 days', async () => { p.backupsSucceed = false; await p.pass(2 * DAY, HOUR); });
