import { mkdtemp, rm } from 'node:fs/promises';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { encryptFile } from './crypt.ts';
import { dump, Proof } from './databases.ts';
import { lockedUntil, nameOf, outdated } from './kept.ts';
import { settings } from './settings.ts';
import { Store } from './store.ts';

/**
 * Backs up each database, then ends: read, restored into an empty PostgreSQL to prove it, encrypted, sent and locked.
 * One that fails does not hold back the others, but the whole counts as failed: the exit code is what the cluster keeps.
 */
const say = (what: string) => console.log(`${new Date().toISOString()} ${what}`);
const { databases, recipient, source, store: at } = settings(process.env);
const store = new Store(at);

async function backUp(database: string, folder: string, proof: Proof): Promise<void> {
  const now = new Date();
  const [read, encrypted] = [join(folder, database), join(folder, `${database}.age`)];
  try {
    const rows = await dump(source, database, read);
    const restored = Object.values(await proof.restore(database, read, rows));
    say(`${database}: restored, ${restored.length} tables, ${restored.reduce((sum, n) => sum + n, 0)} rows`);

    await encryptFile(read, encrypted, recipient);
    const until = lockedUntil(now, await store.backups(database));
    const size = await store.send(nameOf(database, now), encrypted, until);
    say(`${database}: kept as ${nameOf(database, now)}, ${size} bytes, until ${until.toISOString().slice(0, 10)}`);
  } finally {
    await Promise.all([read, encrypted].map((file) => rm(file, { force: true })));
  }
  await forgetOutdated(database, now);
}

/** Once there is a newer one only. What cannot be removed yet is by the next backup: that one succeeded all the same. */
async function forgetOutdated(database: string, now: Date): Promise<void> {
  try {
    for (const { key } of outdated(await store.backups(database), now)) {
      await store.remove(key);
      say(`${database}: ${key} removed, its time is over`);
    }
  } catch (failure) {
    say(`${database}: some former backups could not be removed: ${(failure as Error).message}`);
  }
}

const folder = await mkdtemp(join(tmpdir(), 'pta-backup-'));
let failed = 0;
try {
  const proof = await Proof.start(folder);
  for (const database of databases) {
    await backUp(database, folder, proof).catch((failure) => {
      failed++;
      say(`${database}: FAILED, not backed up: ${(failure as Error).message || failure}`);
    });
  }
  await proof.stop();
} finally {
  await rm(folder, { recursive: true, force: true });
}
if (failed) process.exit(1);
