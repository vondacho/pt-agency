import { execFile } from 'node:child_process';
import { readFileSync } from 'node:fs';
import { createServer, type Server } from 'node:http';
import type { AddressInfo } from 'node:net';
import { promisify } from 'node:util';
import pg from 'pg';
import { SMTPServer } from 'smtp-server';
import { GenericContainer, type StartedTestContainer, Wait } from 'testcontainers';
import { parse } from 'yaml';
import { extensions } from '../../src/extensions/index.ts';
import { settings } from '../../src/settings.ts';
import { watcher, type Watcher } from '../../src/watcher.ts';

const MINUTE = 60_000;
export const SERVICES = ['pta-nats', 'pta-booking', 'pta-invoicing', 'pta-customers-portal', 'pta-zitadel/login'];
const root = new URL('../../../', import.meta.url);

export interface Note { title: string; message: string; tags: string[]; time: number }
export interface Mail { to: string; text: string; subject: string }

/** The platform, played: its cluster, NATS, mailbox and ntfy; PostgreSQL is real, with the services' real tables. */
export class Platform {
  private servers: Server[] = [];
  private postgres!: StartedTestContainer;
  private smtp!: SMTPServer;
  private urls: Record<string, string> = {};
  sql!: pg.Client;
  now = 0;
  watcher!: Watcher;
  ready!: Map<string, boolean>;
  restarts = 0;
  replaced = false;
  /** the backups' job, when the platform has it: undefined, it is gone */
  lastBackup?: number;
  backupsSucceed = true;
  /** PTA_WATCH_BACKUPS */
  backupsWatched = 'false';
  waiting = 0;
  down = new Set<string>();
  /** requests a site refuses before it answers */
  stumbles = 0;
  notes: Note[] = [];
  mails: Mail[] = [];
  signIns = 0;

  async start(): Promise<void> {
    const played: Record<string, (path: string, body: string) => [number, unknown]> = {
      cluster: (path) => this.cluster(path),
      nats: () => [200, { account_details: [{ stream_detail: [{ name: 'PTA_BOOKING', consumer_detail: [
        { name: 'pta-customer', num_pending: 0, num_ack_pending: this.waiting }, { name: 'pta-invoicing', num_pending: 0, num_ack_pending: 0 }] }] }] }],
      ntfy: (path, body) => this.ntfy(path, body),
      site: () => [this.stumbles-- > 0 ? 503 : 200, 'a page'],
      alive: () => [this.watcher.alive() ? 200 : 503, ''],
    };
    for (const [name, answer] of Object.entries(played)) {
      const server = createServer(async (request, response) => {
        if (this.down.has(name)) return void request.socket.destroy();
        let body = '';
        for await (const chunk of request) body += chunk;
        const [status, content] = answer(request.url!, body);
        response.writeHead(status, { 'content-type': 'application/json' }).end(typeof content === 'string' ? content : JSON.stringify(content));
      });
      await new Promise<void>((done) => server.listen(0, '127.0.0.1', done));
      this.servers.push(server);
      this.urls[name] = `http://127.0.0.1:${(server.address() as AddressInfo).port}`;
    }
    this.smtp = new SMTPServer({
      disabledCommands: ['STARTTLS'], allowInsecureAuth: true, logger: false,
      onAuth: (auth, _session, done) => {
        this.signIns++;
        done(this.down.has('mailbox') || auth.password !== 'the-mailboxs' ? new Error('refused') : null, { user: auth.username });
      },
      onData: (stream, session, done) => {
        let raw = '';
        stream.on('data', (chunk) => raw += chunk).on('end', () => {
          const [head, ...rest] = raw.split('\r\n\r\n');
          this.mails.push({ to: (session.envelope.rcptTo[0] as { address: string }).address,
            subject: /^Subject: (.*(?:\r\n .*)*)/m.exec(head)?.[1].replace(/\r\n /g, ' ') ?? '',
            text: rest.join('\n\n').replace(/=\r\n/g, '').replace(/((?:=[0-9A-F]{2})+)/g, (hex) => Buffer.from(hex.replaceAll('=', ''), 'hex').toString()) });
          done();
        });
      },
    });
    await new Promise<void>((done) => this.smtp.listen(0, '127.0.0.1', done));
    this.postgres = await new GenericContainer('postgres:18').withEnvironment({ POSTGRES_PASSWORD: 'admin', POSTGRES_DB: 'pta' })
      .withExposedPorts(5432).withWaitStrategy(Wait.forLogMessage(/ready to accept connections/, 2)).start();
    this.sql = new pg.Client({ host: this.postgres.getHost(), port: this.postgres.getMappedPort(5432), user: 'postgres', password: 'admin', database: 'pta' });
    await this.sql.connect();
    for (const module of ['booking', 'invoicing']) {
      await this.sql.query(`create schema ${module}; set search_path to ${module}`);
      const { databaseChangeLog } = parse(readFileSync(new URL(`pta-${module}/src/main/resources/db/postgresql/changelog.yaml`, root), 'utf8'));
      for (const { changeSet } of databaseChangeLog) for (const change of changeSet?.changes ?? []) await this.sql.query(change.sql.sql);
    }
    await this.sql.query(readFileSync(new URL('scripts/watch-user.sql', root), 'utf8').replace(':password', 'reads-two-tables'));
  }

  async stop(): Promise<void> {
    await this.sql?.end();
    for (const server of this.servers) server.close();
    await new Promise<void>((done) => this.smtp.close(done));
    await this.postgres?.stop();
  }

  /** All is well, on a Wednesday. */
  async reset(): Promise<void> {
    this.now = Date.parse('2027-01-06T10:00:00Z');
    this.lastBackup = this.now - 60 * MINUTE;
    Object.assign(this, { backupsSucceed: true, backupsWatched: 'false', ready: new Map(SERVICES.map((s) => [s, true])), restarts: 0, replaced: false, waiting: 0,
      down: new Set(), stumbles: 0, notes: [], mails: [], signIns: 0 });
    await this.sql.query('truncate booking.outbox, invoicing.orders');
    this.restartWatcher();
    await this.pass(2 * MINUTE);
  }

  restartWatcher(): void {
    const set = settings(this.env());
    this.watcher = watcher(set, () => new Date(this.now), undefined, extensions({ PTA_WATCH_BACKUPS: this.backupsWatched }, set));
  }

  env(): Record<string, string> {
    return {
      PTA_WATCH_SERVICES: SERVICES.join(' '), PTA_WATCH_KUBERNETES_URL: this.urls.cluster, PTA_WATCH_KUBERNETES_TOKEN_FILE: '/dev/null',
      PTA_WATCH_NATS_URL: this.urls.nats, PTA_NTFY_URL: this.urls.ntfy, PTA_NTFY_TOPIC: 'operhythm-3f9a',
      PTA_POSTGRESQL_HOST: this.postgres.getHost(), PTA_POSTGRESQL_PORT: String(this.postgres.getMappedPort(5432)),
      PTA_WATCH_DB_PASSWORD: this.down.has('database') ? 'refused' : 'reads-two-tables',
      PTA_SMTP_HOST: '127.0.0.1', PTA_SMTP_PORT: String((this.smtp.server.address() as AddressInfo).port), PTA_SMTP_STARTTLS: 'false',
      PTA_SMTP_USER: 'no-reply@operhythm.test', PTA_SMTP_PASSWORD: 'the-mailboxs', PTA_SMTP_FROM: 'no-reply@operhythm.test',
      PTA_WATCH_TO: 'operator@operhythm.test',
    };
  }

  /** Time goes by, the watcher looking every {@code step}. */
  async pass(time: number, step = MINUTE): Promise<void> {
    for (const end = this.now + time; this.now < end;) {
      this.now += step;
      while (this.lastBackup && this.backupsSucceed && this.now - this.lastBackup >= 6 * 60 * MINUTE) this.lastBackup += 6 * 60 * MINUTE;
      await this.watcher.look();
    }
  }

  async refundWaits(attempts: number): Promise<void> {
    await this.sql.query('insert into invoicing.orders values ($1, $2, 1, $3, now()) on conflict (id) do update set data = excluded.data',
      ['0d3b', 'fabien-gerard', { status: 'PAID', refunding: true, setAside: false, attempts, customerId: 'c-77', articleName: 'Nina Keller\'s pass', lastError: 'nina@example.com' }]);
  }

  async eventWaits(): Promise<void> {
    await this.sql.query('insert into booking.outbox values ($1, $2, $3)', ['m1', new Date(this.now), { client: 'Nina Keller', email: 'nina@example.com' }]);
  }

  /** The check GitHub runs. */
  async outside(more: Record<string, string> = {}): Promise<{ code: number; said: string }> {
    const env = { ...process.env, PTA_WATCH_ADDRESSES: `${this.urls.site}/ ${this.urls.alive}/pta-watch/alive`, PTA_NTFY_URL: this.urls.ntfy,
      PTA_NTFY_TOPIC: 'operhythm-3f9a', PTA_WATCH_AGAIN_AFTER: '0', NODE_ENV: 'production', ...more };
    return promisify(execFile)(process.execPath, [new URL('pta-watch/src/outside.ts', root).pathname], { env })
      .then((r) => ({ code: 0, said: r.stdout + r.stderr }), (e) => ({ code: e.code, said: e.stdout + e.stderr }));
  }

  private cluster(path: string): [number, unknown] {
    const day = new Date(this.now - 86_400_000).toISOString();
    if (path.endsWith('/cronjobs/pta-backup')) {
      return this.lastBackup ? [200, { metadata: { creationTimestamp: day }, status: { lastSuccessfulTime: new Date(this.lastBackup).toISOString() } }] : [404, {}];
    }
    const pod = (service: string, name: string, ready: boolean) => {
      const [instance, component] = service.split('/');
      return { metadata: { name, creationTimestamp: day, labels: { 'app.kubernetes.io/instance': instance, 'app.kubernetes.io/component': component } },
        status: { conditions: [{ type: 'Ready', status: ready ? 'True' : 'False' }], containerStatuses: [{ restartCount: service === 'pta-booking' ? this.restarts : 0 }] } };
    };
    const items = [...this.ready].map(([s, ready]) => pod(s, `${s.replace('/', '-')}-1`, ready));
    if (this.replaced) items.push(pod('pta-invoicing', 'pta-invoicing-2', false));
    return [200, { items }];
  }

  private ntfy(path: string, body: string): [number, unknown] {
    if (path.includes('/json')) {
      const since = this.now / 1000 - 12 * 3600;
      return [200, this.notes.filter((n) => n.time >= since).map((n) => JSON.stringify({ event: 'message', ...n })).join('\n')];
    }
    const note = JSON.parse(body);
    if (note.topic !== 'operhythm-3f9a') return [403, {}];
    this.notes.push({ ...note, time: this.now / 1000 });
    return [200, {}];
  }
}
