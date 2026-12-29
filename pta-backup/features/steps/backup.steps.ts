import assert from 'node:assert/strict';
import { chmod, mkdtemp, readFile, rm, writeFile } from 'node:fs/promises';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { DeleteObjectCommand, ListObjectVersionsCommand, PutObjectCommand } from '@aws-sdk/client-s3';
import { After, AfterAll, Before, BeforeAll, Given, setDefaultTimeout, Then, When } from '@cucumber/cucumber';
import { generateX25519Identity } from 'age-encryption';
import { decryptFile } from '../../src/crypt.ts';
import { nameOf } from '../../src/kept.ts';
import { Store } from '../../src/store.ts';
import { Platform } from './platform.ts';

setDefaultTimeout(120_000);
const platform = new Platform();
let folder = '';
/** the backup the scenario speaks of */
let key = '';
let failure: unknown;

BeforeAll(() => platform.start());
AfterAll(() => platform.stop());
Before(async () => {
  await platform.reset();
  folder = await mkdtemp(join(tmpdir(), 'pta-backup-'));
  key = '';
  failure = undefined;
});
After(async ({ result }) => {
  if ((result?.status === 'FAILED' || process.env.PTA_SAID) && platform.last) console.log(platform.last.said);
  await rm(folder, { recursive: true });
});

const store = () => new Store({
  endpoint: platform.storeAddress(), region: 'us-east-1', bucket: platform.bucket, accessKey: 'cluster', secretKey: 'the-clusters-secret',
});
const inStore = async (database?: string) => (await store().backups()).filter((b) => !database || b.database === database);
const succeeded = async () => {
  await platform.backUp();
  assert.equal(platform.last!.code, 0, platform.last!.said);
};

When('it is time for a backup', () => platform.backUp());
Given('a backup was made', async () => {
  await succeeded();
  key = (await inStore('pta'))[0].key;
});

Then("the services' database and the accounts' are both in the store", async () => {
  assert.equal(platform.last!.code, 0, platform.last!.said);
  assert.deepEqual((await inStore()).map((b) => b.database).sort(), ['pta', 'zitadel']);
});
Then("the services' database is in the store", async () => {
  assert.deepEqual((await inStore()).map((b) => b.database), ['pta']);
});
Then('each was restored into an empty database first, with all its rows', () => {
  // 200 sessions and nothing to send; 50 users and their count
  assert.match(platform.last!.said, /pta: restored, 2 tables, 200 rows/);
  assert.match(platform.last!.said, /zitadel: restored, 2 tables, 51 rows/);
});
Then('the backup counts as failed', () => assert.notEqual(platform.last!.code, 0, platform.last!.said));

Given('what is read of the databases is damaged from now on', async () => {
  // PostgreSQL's own tool, whose file loses its end
  const tool = join(folder, 'pg_dump');
  await writeFile(tool, '#!/bin/bash\n/usr/lib/postgresql/18/bin/pg_dump "$@" || exit\n'
    + 'for a in "$@"; do case $a in --file=*) f=${a#--file=};; esac; done\ntruncate -s -200 "$f"\n');
  await chmod(folder, 0o755);
  await chmod(tool, 0o755);
  platform.mounts = ['-v', `${folder}:/broken:ro`, '-e', 'PATH=/broken:/usr/local/bin:/usr/bin:/bin:/usr/lib/postgresql/18/bin'];
});
Given('the store no longer lets the cluster in', () => { platform.settings.PTA_BACKUP_S3_SECRET_KEY = 'another-secret'; });
Given("the accounts' database does not answer", () => { platform.settings.PTA_BACKUP_DATABASES = 'gone pta'; });
Then('the earlier backup is still there, alone', async () => {
  assert.deepEqual((await inStore('pta')).map((b) => b.key), [key]);
});

When("it is opened without the owner's key", async () => {
  const file = join(folder, 'stolen');
  await store().fetch(key, file);
  failure = await decryptFile(file, join(folder, 'open'), await generateX25519Identity()).then(() => undefined, (e) => e);
});
Then('nothing of it can be read', async () => {
  assert.ok(failure, 'it could be opened');
  const stolen = await readFile(join(folder, 'stolen'), 'latin1');
  // nor what a dump begins with, nor the names of its tables
  for (const word of ['PGDMP', 'session', 'fabien']) assert.ok(!stolen.includes(word), word);
});

let refused: unknown[] = [];
When("it is replaced and deleted with the cluster's own access to the store", async () => {
  const s3 = platform.client();
  const Bucket = platform.bucket;
  const { Versions } = await s3.send(new ListObjectVersionsCommand({ Bucket, Prefix: key }));
  refused = [await s3.send(new DeleteObjectCommand({ Bucket, Key: key, VersionId: Versions![0].VersionId, BypassGovernanceRetention: true }))
    .then(() => undefined, (e) => e)];
  await s3.send(new PutObjectCommand({ Bucket, Key: key, Body: 'nothing any more' }));
  await s3.send(new DeleteObjectCommand({ Bucket, Key: key }));
});
Then('the store keeps the first one, whatever is asked', async () => {
  assert.equal((refused[0] as Error | undefined)?.name, 'AccessDenied');
  const { Versions } = await platform.client().send(new ListObjectVersionsCommand({ Bucket: platform.bucket, Prefix: key }));
  assert.equal(Versions!.length, 2);
});
Then('the owner still finds and reads it', async () => {
  const file = join(folder, 'found');
  await store().fetch(key, file);
  await decryptFile(file, join(folder, 'read'), platform.key);
  assert.ok((await readFile(join(folder, 'read'), 'latin1')).startsWith('PGDMP'));
});

Given('a backup made {int} days ago, the {word} of its day', async (days: number, which: 'first' | 'second') => {
  const day = new Date(Date.now() - days * 864e5);
  // the hour of now, so that it is as old as said: the other one of the day around it
  const other = new Date(which === 'second' ? day.toISOString().slice(0, 10) : day.getTime() + 1000);
  for (const at of [day, other]) {
    await platform.client().send(new PutObjectCommand({ Bucket: platform.bucket, Key: nameOf('pta', at), Body: 'old' }));
  }
  key = nameOf('pta', day);
});
Then(/^it is (kept|gone)$/, async (afterwards: string) => {
  assert.equal((await inStore('pta')).some((b) => b.key === key), afterwards === 'kept', platform.last!.said);
  const { Versions } = await platform.client().send(new GetVersions(key));
  assert.equal(Versions?.length ?? 0, afterwards === 'kept' ? 1 : 0);
});
class GetVersions extends ListObjectVersionsCommand {
  constructor(prefix: string) { super({ Bucket: platform.bucket, Prefix: prefix }); }
}

Given("Alice has an account, and has booked Monday's class", async () => {
  await platform.sql('pta', `insert into booking.session values ('monday', 'fabien', '{"bookings": ["alice"]}')`);
  await platform.sql('zitadel', `insert into projections.users values ('alice', 'alice@example.ch')`);
});
Given('both databases are lost', () => platform.sql('postgres', 'drop database pta with (force); drop database zitadel with (force);'));
When('the owner restores the last backup with their key', async () => {
  for (const database of ['pta', 'zitadel']) {
    const last = (await inStore(database)).at(-1)!;
    await store().fetch(last.key, join(folder, 'encrypted'));
    await decryptFile(join(folder, 'encrypted'), join(folder, database), platform.key);
    await platform.postgres.copyFilesToContainer([{ source: join(folder, database), target: `/tmp/${database}` }]);
    // as scripts/restore-backup.sh does, beside the live one, with its owners and their rights
    await platform.sql('postgres', `create database ${database}_restored`);
    const { exitCode, output } = await platform.postgres.exec(
      ['pg_restore', '-U', 'postgres', '--exit-on-error', '-d', `${database}_restored`, `/tmp/${database}`]);
    assert.equal(exitCode, 0, output);
  }
});
Then("Alice's booking and her account are there", async () => {
  assert.equal(await platform.sql('pta_restored', "set role booking; select data->'bookings'->>0 from booking.session where id = 'monday'"), 'alice');
  assert.equal(await platform.sql('zitadel_restored', "select email from projections.users where id = 'alice'"), 'alice@example.ch');
});
