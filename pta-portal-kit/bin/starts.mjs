// A built server starts as it does in its image: that one file, away from the repository's node_modules. The tests and
// the scenarios run the sources, so nothing else would see a bundle that Node refuses.
import { spawn } from 'node:child_process';
import { copyFileSync, mkdtempSync, rmSync } from 'node:fs';
import { createServer } from 'node:net';
import { tmpdir } from 'node:os';
import { join } from 'node:path';

function freePort() {
  return new Promise((resolve, reject) => {
    const server = createServer().once('error', reject).listen(0, 'localhost', () => {
      const { port } = server.address();
      server.close(() => resolve(port));
    });
  });
}

/** Resolves once the server answers its health check; fails with what it said when it stops, or after {@code seconds}. */
export async function starts(file, seconds = 30) {
  const folder = mkdtempSync(join(tmpdir(), 'pta-portal-'));
  copyFileSync(file, join(folder, 'server.mjs'));
  const [port, management] = [await freePort(), await freePort()];
  const server = spawn(process.execPath, ['server.mjs'], {
    cwd: folder,
    env: {
      ...process.env, NODE_ENV: 'development', PORT: String(port), PTA_MANAGEMENT_PORT: String(management),
      // required to start; nobody signs in here
      PTA_OIDC_CLIENT_ID: 'none', PTA_OIDC_SECRET: 'none',
    },
  });
  let said = '';
  server.stdout.on('data', (data) => { said += data; });
  server.stderr.on('data', (data) => { said += data; });
  const gone = new Promise((resolve) => server.once('close', resolve));
  try {
    for (const end = Date.now() + seconds * 1000; Date.now() < end;) {
      if (server.exitCode !== null || server.signalCode !== null) break;
      const up = await fetch(`http://localhost:${management}/q/health/ready`).then((r) => r.ok, () => false);
      if (up) return;
      await new Promise((resolve) => setTimeout(resolve, 100));
    }
    throw new Error(`${file} does not start:\n${said}`);
  } finally {
    server.kill('SIGKILL');
    await gone;
    rmSync(folder, { recursive: true, force: true });
  }
}
