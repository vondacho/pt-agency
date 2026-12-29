import { createHash, type Hash } from 'node:crypto';
import { createReadStream, createWriteStream } from 'node:fs';
import { Readable, Transform } from 'node:stream';
import { pipeline } from 'node:stream/promises';
import {
  DeleteObjectCommand, GetObjectCommand, ListObjectVersionsCommand, PutObjectCommand, S3Client,
} from '@aws-sdk/client-s3';
import { type Backup, backupOf } from './kept.ts';

export interface StoreSettings {
  endpoint: string;
  region: string;
  bucket: string;
  accessKey: string;
  secretKey: string;
}

/** One version of a file: the store keeps the former ones when a file is replaced or deleted. */
interface Version {
  key: string;
  id?: string;
  at: number;
  /** what stands for a deletion */
  marker: boolean;
}

/**
 * The S3 store, whose files are locked when they are sent (Object Lock, compliance): until their time nobody deletes that
 * version, the platform's owner included. A name can be given to a newer version, or hidden: the oldest one is the
 * backup, whatever came after.
 */
export class Store {
  readonly s3: S3Client;
  readonly bucket: string;

  constructor(settings: StoreSettings) {
    this.bucket = settings.bucket;
    this.s3 = new S3Client({
      endpoint: settings.endpoint, region: settings.region, forcePathStyle: true,
      credentials: { accessKeyId: settings.accessKey, secretAccessKey: settings.secretKey },
      // the checks of AWS alone, which other stores refuse
      requestChecksumCalculation: 'WHEN_REQUIRED', responseChecksumValidation: 'WHEN_REQUIRED',
    });
  }

  /** Sends the file, locked; then reads it back, to compare. */
  async send(key: string, file: string, until: Date): Promise<number> {
    const [md5, sent] = await Promise.all([digest(createReadStream(file), 'md5'), digest(createReadStream(file), 'sha256')]);
    await this.s3.send(new PutObjectCommand({
      Bucket: this.bucket, Key: key, Body: createReadStream(file), ContentLength: sent.size, ContentMD5: md5.hash.toString('base64'),
      ObjectLockMode: 'COMPLIANCE', ObjectLockRetainUntilDate: until,
    }));
    const kept = await digest(await this.read(key), 'sha256');
    if (!kept.hash.equals(sent.hash)) throw new Error(`the store does not hold ${key} as it was sent`);
    return sent.size;
  }

  async fetch(key: string, to: string): Promise<void> {
    await pipeline(await this.read(key), createWriteStream(to, { mode: 0o600 }));
  }

  /** The backups there, the oldest first. */
  async backups(database = ''): Promise<Backup[]> {
    const keys = new Set((await this.versions(database && `${database}/`)).filter((v) => !v.marker).map((v) => v.key));
    return [...keys].map(backupOf).filter((b) => b !== undefined).sort((a, b) => a.at.getTime() - b.at.getTime());
  }

  /** Every version of it. */
  async remove(key: string): Promise<void> {
    for (const version of await this.versions(key)) {
      if (version.key === key) {
        await this.s3.send(new DeleteObjectCommand({ Bucket: this.bucket, Key: key, VersionId: version.id }));
      }
    }
  }

  private async read(key: string): Promise<Readable> {
    const first = (await this.versions(key)).filter((v) => v.key === key && !v.marker).at(-1);
    if (!first) throw new Error(`no ${key} in the store`);
    const { Body } = await this.s3.send(new GetObjectCommand({ Bucket: this.bucket, Key: key, VersionId: first.id }));
    return Body as Readable;
  }

  /** The newest of each key first, as S3 lists them. */
  async versions(prefix: string): Promise<Version[]> {
    const all: Version[] = [];
    let next: { KeyMarker?: string; VersionIdMarker?: string } | undefined = {};
    while (next) {
      const page = await this.s3.send(new ListObjectVersionsCommand({ Bucket: this.bucket, Prefix: prefix, ...next })) as
        Awaited<ReturnType<S3Client['send']>> & import('@aws-sdk/client-s3').ListObjectVersionsCommandOutput;
      const of = (marker: boolean) => (v: { Key?: string; VersionId?: string; LastModified?: Date }) =>
        ({ key: v.Key!, id: v.VersionId, at: v.LastModified?.getTime() ?? 0, marker });
      all.push(...(page.Versions ?? []).map(of(false)), ...(page.DeleteMarkers ?? []).map(of(true)));
      next = page.IsTruncated ? { KeyMarker: page.NextKeyMarker, VersionIdMarker: page.NextVersionIdMarker } : undefined;
    }
    return all;
  }
}

async function digest(from: Readable, algorithm: string): Promise<{ hash: Buffer; size: number }> {
  const hash: Hash = createHash(algorithm);
  let size = 0;
  await pipeline(from, new Transform({
    transform(chunk: Buffer, _, done) { hash.update(chunk); size += chunk.length; done(); },
  }));
  return { hash: hash.digest(), size };
}
