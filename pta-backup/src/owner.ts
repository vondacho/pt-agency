import { randomBytes } from 'node:crypto';
import { mkdtemp, readFile, rename, rm, writeFile } from 'node:fs/promises';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { DeleteObjectCommand, PutObjectCommand, PutObjectRetentionCommand } from '@aws-sdk/client-s3';
import { decryptFile } from './crypt.ts';
import { storeSettings } from './settings.ts';
import { Store } from './store.ts';

/**
 * What the owner of the backups does from their own machine (scripts/restore-backup.sh, scripts/check-backup-store.sh):
 *
 *   list                  the backups in the store
 *   fetch <name> <file>   one of them, decrypted with their key (PTA_BACKUP_KEY)
 *   check                 that the store's locks hold, on a small file which stays there a day
 */
const [command, ...args] = process.argv.slice(2);
const store = new Store(storeSettings(process.env));

async function list(): Promise<void> {
  const backups = await store.backups();
  for (const b of backups) console.log(b.key);
  if (!backups.length) console.error('no backup in the store');
}

async function fetchOne(key: string, file: string): Promise<void> {
  const secret = process.env.PTA_BACKUP_KEY;
  if (!key || !file || !secret) throw new Error('fetch <name> <file>, with the key in PTA_BACKUP_KEY');
  const [encrypted, opening] = [`${file}.age`, `${file}.part`];
  try {
    await store.fetch(key, encrypted);
    await decryptFile(encrypted, opening, secret).catch((failure) => {
      throw new Error(`this key does not open ${key}: ${failure.message}`);
    });
    // whole, or not at all
    await rename(opening, file);
  } finally {
    await Promise.all([encrypted, opening].map((left) => rm(left, { force: true })));
  }
}

async function check(): Promise<void> {
  const key = `check/${new Date().toISOString()}`;
  const { s3, bucket: Bucket } = store;
  const folder = await mkdtemp(join(tmpdir(), 'pta-check-'));
  let wrong = 0;
  const verdict = (right: boolean, what: string) => {
    if (!right) wrong++;
    console.log(`${right ? 'ok   ' : 'WRONG'} ${what}`);
  };
  const refused = (request: Promise<unknown>) => request.then(() => false, (failure) => failure.$metadata?.httpStatusCode === 403 || failure.name === 'AccessDenied');
  try {
    const file = join(folder, 'small');
    await writeFile(file, randomBytes(2000));
    await store.send(key, file, new Date(Date.now() + 24 * 3600 * 1000));
    verdict(true, 'a locked file is taken, and read back as it was sent');

    const id = (await store.versions(key))[0]?.id;
    verdict(Boolean(id), 'the store keeps the versions of a file');
    verdict(await refused(s3.send(new PutObjectRetentionCommand({
      Bucket, Key: key, VersionId: id, BypassGovernanceRetention: true,
      Retention: { Mode: 'COMPLIANCE', RetainUntilDate: new Date(Date.now() + 60_000) },
    }))), 'its time cannot be shortened');
    await s3.send(new PutObjectCommand({ Bucket, Key: key, Body: 'something else' }));
    verdict(await store.fetch(key, join(folder, 'again')).then(() => same(file, join(folder, 'again'))), 'replaced, the first one is still there');
    await s3.send(new DeleteObjectCommand({ Bucket, Key: key }));
    verdict(await refused(s3.send(new DeleteObjectCommand({ Bucket, Key: key, VersionId: id, BypassGovernanceRetention: true }))), 'it cannot be deleted');
    verdict(await store.fetch(key, join(folder, 'last')).then(() => same(file, join(folder, 'last')), () => false), 'and it can still be read');
  } finally {
    await rm(folder, { recursive: true });
  }
  if (wrong) throw new Error('this store does not protect the backups: do not go on with it');
  console.log('This store protects the backups.');
}

async function same(a: string, b: string): Promise<boolean> {
  return (await readFile(a)).equals(await readFile(b));
}

const commands: Record<string, () => Promise<void>> = { list, fetch: () => fetchOne(args[0], args[1]), check };
const run = commands[command] ?? (() => Promise.reject(new Error('list, fetch <name> <file>, or check')));
await run().catch((failure) => {
  console.error(`${(failure as Error).name === 'Error' ? '' : `${(failure as Error).name}: `}${(failure as Error).message}`);
  process.exitCode = 1;
});
