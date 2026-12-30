import { readFile } from 'node:fs/promises';
import { createTransport } from 'nodemailer';
import pg from 'pg';
import type { MailSettings, Settings } from './settings.ts';
import type { Finding, Looked } from './told.ts';

const MINUTE = 60_000, HOUR = 60 * MINUTE;
const PATIENCE = 10_000;

export interface Check {
  name: string;
  /** what did not answer when it fails */
  of: string;
  look(now: Date): Promise<Finding[]>;
  /** its line in the weekly e-mail, if it has one: what happened since the last */
  week?(at: (date: Date) => string): string;
}

/** One check, which never fails: what it could not look at, it says. */
export async function looked(check: Check, now: Date, failed: (why: string) => void): Promise<Looked> {
  try {
    return { check: check.name, findings: await check.look(now) };
  } catch (e) {
    failed(`${check.of}: ${(e as Error).message}`);
    return { check: check.name, findings: [], silent: check.of };
  }
}

async function json(url: string, headers: Record<string, string> = {}): Promise<{ status: number; body: any }> {
  const response = await fetch(url, { headers, signal: AbortSignal.timeout(PATIENCE) });
  if (!response.ok && response.status !== 404) throw new Error(`${new URL(url).pathname} answers ${response.status}`);
  return { status: response.status, body: await response.json() };
}

interface Pod {
  metadata: { name: string; creationTimestamp: string; deletionTimestamp?: string; labels?: Record<string, string> };
  status: { conditions?: { type: string; status: string }[]; containerStatuses?: { restartCount: number }[] };
}

/** Kubernetes' API, read with the pod's own service account, in one namespace. */
export class Cluster {
  constructor(private settings: Settings['cluster']) {}

  async get(api: string, what: string): Promise<{ status: number; body: any }> {
    // the token is renewed in its file, every hour
    const token = (await readFile(this.settings.tokenFile, 'utf8')).trim();
    return json(`${this.settings.url}/${api}/namespaces/${this.settings.namespace}/${what}`, { authorization: `Bearer ${token}` });
  }
}

/** Every service and portal has a pod which is ready, and none keeps restarting. */
export function pods(settings: Settings['cluster']): Check {
  const cluster = new Cluster(settings);
  // each pod's restarts, as counted at each look of the last hour
  const counted = new Map<string, { at: number; restarts: number }[]>();
  return {
    name: 'pods', of: 'the cluster',
    async look(now) {
      const { status, body } = await cluster.get('api/v1', 'pods');
      if (status !== 200) throw new Error(`pods answers ${status}`);
      const pods = (body.items as Pod[]).filter((pod) => !pod.metadata.deletionTimestamp);
      const names = new Set(pods.map((pod) => pod.metadata.name));
      for (const gone of counted.keys()) if (!names.has(gone)) counted.delete(gone);
      const findings: Finding[] = [];
      for (const service of settings.services) {
        const [instance, component] = service.split('/');
        const mine = pods.filter(({ metadata: { labels } }) => labels?.['app.kubernetes.io/instance'] === instance
          && (!component || labels['app.kubernetes.io/component'] === component));
        const name = component ? `${instance} (${component})` : instance;
        if (!mine.some((pod) => pod.status.conditions?.some((c) => c.type === 'Ready' && c.status === 'True'))) {
          findings.push({ what: `${name} is not ready`, after: 5 * MINUTE, todo: 'read its last lines, then restart it or go back to the version before.' });
        }
        if (mine.some((pod) => restartsWithinAnHour(pod, now.getTime()) >= 3)) {
          findings.push({ what: `${name} keeps restarting`, after: 0, todo: 'read the last lines of the container before (kubectl logs --previous).' });
        }
      }
      return findings;
    },
  };

  function restartsWithinAnHour({ metadata, status }: Pod, now: number): number {
    const restarts = (status.containerStatuses ?? []).reduce((sum, c) => sum + c.restartCount, 0);
    const born = Date.parse(metadata.creationTimestamp);
    const counts = counted.get(metadata.name) ?? (now - born < HOUR ? [{ at: born, restarts: 0 }] : []);
    const recent = [...counts, { at: now, restarts }].filter((c) => now - c.at <= HOUR);
    counted.set(metadata.name, recent);
    return restarts - recent[0].restarts;
  }
}

/** Each event is applied soon: no consumer of NATS's streams keeps some waiting. */
export function events(url: string): Check {
  return {
    name: 'events', of: 'NATS',
    async look() {
      const { status, body } = await json(`${url}/jsz?consumers=true`);
      if (status !== 200) throw new Error(`jsz answers ${status}`);
      const consumers = (body.account_details ?? []).flatMap((a: any) => a.stream_detail ?? []).flatMap((s: any) => s.consumer_detail ?? []);
      return consumers.filter((c: any) => c.num_pending + c.num_ack_pending > 0).map((c: any) => ({
        what: `events wait for ${c.name}, or cannot be applied`, after: 30 * MINUTE,
        todo: 'its logs say which ("not applied", "not refunded"); they are tried again by themselves.',
      }));
    },
  };
}

/** pta-invoicing tries a refund each minute 10 times, then less and less often, each hour at the least (Order.activationDue). */
export function triedFor(attempts: number): number {
  let minutes = Math.min(attempts, 10);
  for (let a = 10; a < attempts; a++) minutes += Math.min(60, 2 ** Math.min(6, a - 9));
  return minutes * MINUTE;
}

/** What waits in the database: only counts and times are read. */
export function database(settings: Settings['database']): Check {
  return {
    name: 'database', of: 'the database',
    async look(now) {
      const client = new pg.Client({ ...settings, connectionTimeoutMillis: PATIENCE, query_timeout: PATIENCE, application_name: 'pta-watch' });
      client.on('error', () => {});
      try {
        await client.connect();
        const { rows: [unsent] } = await client.query('select min(kept_at) as oldest from booking.outbox');
        const { rows: [refunds] } = await client.query(`select max((data->>'attempts')::int) as attempts from invoicing.orders
          where data->>'status' = 'PAID' and data->>'refunding' = 'true' and coalesce(data->>'setAside', 'false') = 'false'`);
        const findings: Finding[] = [];
        if (unsent.oldest) {
          findings.push({ what: 'pta-booking cannot send its events', after: 10 * MINUTE, since: unsent.oldest,
            todo: 'look at NATS; they leave by themselves once it answers.' });
        }
        if (refunds.attempts !== null) {
          findings.push({ what: 'a payment to be given back is not', after: 24 * HOUR, atLeastSince: new Date(now.getTime() - triedFor(refunds.attempts)),
            todo: 'the Payments page of the back office shows it; Stripe says why it refuses.' });
        }
        return findings;
      } finally {
        await client.end().catch(() => {});
      }
    },
  };
}

export function transport({ host, port, user, password, startTls }: MailSettings) {
  return createTransport({ host, port, secure: port === 465, requireTLS: startTls && port !== 465, auth: { user, pass: password },
    connectionTimeout: PATIENCE, greetingTimeout: PATIENCE, socketTimeout: PATIENCE });
}

/** The platform's mailbox lets it in. Tried every ten minutes: a mailbox closes to who signs in too often. */
export function mailbox(settings: MailSettings, failed: (why: string) => void): Check {
  let tried = -Infinity, found: Finding[] = [];
  return {
    name: 'mailbox', of: 'the mailbox',
    async look(now) {
      if (now.getTime() - tried < 10 * MINUTE) return found;
      tried = now.getTime();
      const mail = transport(settings);
      found = await mail.verify().then(() => [], (e) => {
        failed(`the mailbox: ${e.message}`);
        return [{ what: 'the mailbox refuses the platform\'s sign-in', after: 30 * MINUTE,
          todo: 'no e-mail leaves, codes to sign in included: sign in to it yourself, then check its password in the Secrets.' }];
      });
      mail.close();
      return found;
    },
  };
}
