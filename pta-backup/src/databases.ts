import { execFile } from 'node:child_process';
import { mkdir } from 'node:fs/promises';
import { join } from 'node:path';
import { promisify } from 'node:util';
import pg from 'pg';

const run = promisify(execFile);
/** One of PostgreSQL's tools; what it says when it fails, never its environment. */
async function tool(name: string, args: string[], env: Record<string, string> = {}): Promise<void> {
  await run(name, args, { env: { PATH: process.env.PATH, ...env }, maxBuffer: 1e8 }).catch((failure) => {
    throw new Error(`${name}: ${String(failure.stderr || failure.message).trim().slice(-1000)}`);
  });
}

export interface Source {
  host: string;
  port: number;
  user: string;
  password: string;
}

/** Rows by table. */
export type Rows = Record<string, number>;

async function rowsOf(client: pg.Client): Promise<Rows> {
  const { rows: tables } = await client.query<{ name: string }>(`
    select format('%I.%I', n.nspname, c.relname) as name from pg_class c join pg_namespace n on n.oid = c.relnamespace
    where c.relkind in ('r', 'm') and c.relpersistence <> 't' and n.nspname not in ('pg_catalog', 'information_schema') and n.nspname not like 'pg\\_toast%'
    order by 1`);
  const rows: Rows = {};
  for (const { name } of tables) {
    rows[name] = Number((await client.query(`select count(*) as n from ${name}`)).rows[0].n);
  }
  return rows;
}

/** Reads the whole database into the file, and counts its rows at the very same moment: nobody waits meanwhile. */
export async function dump(source: Source, database: string, file: string): Promise<Rows> {
  const client = new pg.Client({ ...source, database, connectionTimeoutMillis: 20_000 });
  // said by the query under way too
  client.on('error', () => {});
  await client.connect();
  try {
    await client.query('begin transaction isolation level repeatable read read only');
    const { rows: [{ moment }] } = await client.query('select pg_export_snapshot() as moment');
    await tool('pg_dump', ['--format=custom', `--snapshot=${moment}`, `--file=${file}`, '--no-password',
      '-h', source.host, '-p', String(source.port), '-U', source.user, database], { PGPASSWORD: source.password });
    return await rowsOf(client);
  } finally {
    await client.end();
  }
}

/** A PostgreSQL of its own, empty, for the time of a check: reached by a socket in its folder only. */
export class Proof {
  private constructor(private readonly folder: string) {}

  static async start(folder: string): Promise<Proof> {
    const sockets = join(folder, 'socket');
    await mkdir(sockets);
    await tool('initdb', ['-D', join(folder, 'data'), '-U', 'postgres', '--auth=trust', '--no-sync', '--encoding=UTF8', '--locale=C.UTF-8']);
    // what is thrown away need not survive a power cut
    await tool('pg_ctl', ['start', '-w', '-D', join(folder, 'data'), '-l', join(folder, 'log'),
      '-o', `-c listen_addresses='' -c unix_socket_directories='${sockets}' -c fsync=off -c full_page_writes=off -c shared_buffers=64MB`]);
    return new Proof(folder);
  }

  /** Restores the dump: it must hold every table, with as many rows as there were. */
  async restore(database: string, file: string, expected: Rows): Promise<Rows> {
    const host = join(this.folder, 'socket');
    await tool('createdb', ['-h', host, '-U', 'postgres', '--template=template0', database]);
    // the owners and their rights are in the dump, but not their roles here
    await tool('pg_restore', ['-h', host, '-U', 'postgres', '-d', database, '--no-owner', '--no-privileges', '--exit-on-error', file]);
    const client = new pg.Client({ host, user: 'postgres', database });
    await client.connect();
    const restored = await rowsOf(client).finally(() => client.end());
    for (const table of new Set([...Object.keys(expected), ...Object.keys(restored)])) {
      if (expected[table] !== restored[table]) {
        throw new Error(`${table} had ${expected[table] ?? 'no'} rows, ${restored[table] ?? 'none'} once restored`);
      }
    }
    await tool('dropdb', ['-h', host, '-U', 'postgres', database]);
    return restored;
  }

  async stop(): Promise<void> {
    await tool('pg_ctl', ['stop', '-D', join(this.folder, 'data'), '-m', 'immediate']);
  }
}
