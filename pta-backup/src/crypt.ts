import { createReadStream, createWriteStream } from 'node:fs';
import { Readable } from 'node:stream';
import { pipeline } from 'node:stream/promises';
import type { ReadableStream } from 'node:stream/web';
import { Decrypter, Encrypter } from 'age-encryption';

/** Encrypted for the owner of the key (age): whoever encrypts cannot read it again. */
export async function encryptFile(from: string, to: string, recipient: string): Promise<void> {
  const encrypter = new Encrypter();
  encrypter.addRecipient(recipient);
  await through(from, to, (file) => encrypter.encrypt(file));
}

/** With the owner's key, AGE-SECRET-KEY-…; it fails when it is another one, or when the file was changed. */
export async function decryptFile(from: string, to: string, key: string): Promise<void> {
  const decrypter = new Decrypter();
  decrypter.addIdentity(key.trim());
  await through(from, to, (file) => decrypter.decrypt(file));
}

type Bytes = globalThis.ReadableStream<Uint8Array>;
async function through(from: string, to: string, change: (file: Bytes) => Promise<Bytes>): Promise<void> {
  const changed = await change(Readable.toWeb(createReadStream(from)) as unknown as Bytes);
  await pipeline(Readable.fromWeb(changed as unknown as ReadableStream), createWriteStream(to, { mode: 0o600 }));
}
