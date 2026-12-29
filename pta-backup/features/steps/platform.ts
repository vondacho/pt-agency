import { execFile } from 'node:child_process';
import { promisify } from 'node:util';
import { CreateBucketCommand, S3Client } from '@aws-sdk/client-s3';
import { generateX25519Identity, identityToRecipient } from 'age-encryption';
import { GenericContainer, Network, type StartedNetwork, type StartedTestContainer, Wait } from 'testcontainers';

const run = promisify(execFile);

/**
 * What a backup needs, for real: PostgreSQL with the platform's two databases, a store which locks files (Versity's S3
 * gateway), and the image of the backup, run as the cluster would.
 */
export class Platform {
  network!: StartedNetwork;
  postgres!: StartedTestContainer;
  s3!: StartedTestContainer;
  bucket = '';
  private buckets = 0;
  /** the owner's key: the backup only gets its public half */
  key = '';
  recipient = '';
  readonly settings: Record<string, string> = {};
  /** more of docker run's options, e.g. a tool replaced by a broken one */
  mounts: string[] = [];
  last?: { code: number; said: string };

  async start(): Promise<void> {
    this.network = await new Network().start();
    [this.postgres, this.s3] = await Promise.all([
      new GenericContainer('postgres:18').withNetwork(this.network).withNetworkAliases('database')
        .withEnvironment({ POSTGRES_PASSWORD: 'admin' })
        .withWaitStrategy(Wait.forLogMessage(/ready to accept connections/, 2)).start(),
      new GenericContainer('versity/versitygw:v1.12.0').withNetwork(this.network).withNetworkAliases('store')
        .withEnvironment({ ROOT_ACCESS_KEY: 'cluster', ROOT_SECRET_KEY: 'the-clusters-secret' })
        .withEntrypoint(['sh', '-c', 'mkdir -p /tmp/files /tmp/versions; exec versitygw posix --versioning-dir /tmp/versions /tmp/files'])
        .withExposedPorts(7070).withWaitStrategy(Wait.forLogMessage(/listening on/)).start(),
    ]);
    this.key = await generateX25519Identity();
    this.recipient = await identityToRecipient(this.key);
  }

  async stop(): Promise<void> {
    await Promise.all([this.postgres?.stop(), this.s3?.stop()]);
    await this.network?.stop();
  }

  /** As new: both databases with someone in them, an empty store. */
  async reset(): Promise<void> {
    this.mounts = [];
    this.last = undefined;
    this.bucket = `backups-${++this.buckets}`;
    await this.client().send(new CreateBucketCommand({ Bucket: this.bucket, ObjectLockEnabledForBucket: true }));
    Object.assign(this.settings, {
      PTA_POSTGRESQL_HOST: 'database', PTA_BACKUP_DB_PASSWORD: 'reads-all',
      PTA_BACKUP_DATABASES: 'pta zitadel',
      PTA_BACKUP_S3_ENDPOINT: 'http://store:7070', PTA_BACKUP_S3_REGION: 'us-east-1', PTA_BACKUP_S3_BUCKET: this.bucket,
      PTA_BACKUP_S3_ACCESS_KEY: 'cluster', PTA_BACKUP_S3_SECRET_KEY: 'the-clusters-secret',
      PTA_BACKUP_RECIPIENT: this.recipient,
    });
    await this.sql('postgres', `
      drop database if exists pta with (force); drop database if exists zitadel with (force);
      drop database if exists pta_restored with (force); drop database if exists zitadel_restored with (force);
      create database pta; create database zitadel;`);
    await this.sql('postgres', `do $$ begin
      create role booking; create role backup login password 'reads-all'; grant pg_read_all_data to backup;
      exception when duplicate_object then null; end $$`);
    await this.sql('pta', `
      create schema booking authorization booking; revoke all on schema public from booking; set role booking;
      create table booking.session (id text primary key, tenant_id text not null, data jsonb not null);
      create index on booking.session ((data->>'day'));
      insert into booking.session select 'session-' || n, 'fabien', jsonb_build_object('day', n) from generate_series(1, 200) n;
      create table booking.outbox (id text primary key)`);
    await this.sql('zitadel', `
      create schema projections; create table projections.users (id text primary key, email text, picture bytea);
      insert into projections.users select 'user-' || n, n || '@example.ch', decode(md5(n::text), 'hex') from generate_series(1, 50) n;
      create materialized view projections.count as select count(*) from projections.users`);
  }

  async sql(database: string, statements: string): Promise<string> {
    const { output, exitCode } = await this.postgres.exec(
      ['psql', '-U', 'postgres', '-d', database, '-v', 'ON_ERROR_STOP=1', '-qAt',
        ...statements.split(/;\s*\n?(?![^$]*\$\$)/).filter((s) => s.trim()).flatMap((s) => ['-c', s])]);
    if (exitCode !== 0) throw new Error(output);
    return output.trim();
  }

  /** The store, as the cluster may use it. */
  client(): S3Client {
    return new S3Client({
      endpoint: this.storeAddress(), region: 'us-east-1', forcePathStyle: true,
      credentials: { accessKeyId: 'cluster', secretAccessKey: 'the-clusters-secret' },
    });
  }

  storeAddress(): string {
    return `http://${this.s3.getHost()}:${this.s3.getMappedPort(7070)}`;
  }

  /** The image, as the cluster's job runs it: another user than root, without any right. */
  async backUp(): Promise<void> {
    const env = Object.entries(this.settings).flatMap(([name, value]) => ['-e', `${name}=${value}`]);
    this.last = await run('docker', ['run', '--rm', '--network', this.network.getName(), '--cap-drop', 'ALL', '--read-only',
      '--tmpfs', '/tmp:mode=1777', ...env, ...this.mounts, 'pta-backup:test'], { maxBuffer: 1e7 })
      .then(({ stdout, stderr }) => ({ code: 0, said: stdout + stderr }),
        (failure) => ({ code: failure.code as number, said: `${failure.stdout}${failure.stderr}` }));
  }
}
