#!/usr/bin/env node
// A portal in development: its server (tsx watch, restarted on change) in front of the Angular dev server (live
// reload). Usage, from the portal's folder: pta-portal-dev <Angular dev server port>.
import { spawn } from 'node:child_process';

const port = process.argv[2] ?? '4200';
const children = [];

function run(command, args, { env = {}, cwd } = {}) {
  const child = spawn(command, args, { stdio: 'inherit', cwd, env: { ...process.env, ...env } });
  children.push(child);
  child.on('exit', (code) => stop(code ?? 0));
  return child;
}

let stopping = false;
function stop(code) {
  if (stopping) return;
  stopping = true;
  for (const child of children) if (child.exitCode === null) child.kill('SIGTERM');
  setTimeout(() => process.exit(code), 2000).unref();
}
process.on('SIGTERM', () => stop(0));
process.on('SIGINT', () => stop(0));

run('ng', ['serve', '--port', port, '--host', 'localhost'], { cwd: 'webui' });
run('tsx', ['watch', '--clear-screen=false', 'src/main.ts'], {
  env: { NODE_ENV: 'development', PTA_DEV_SERVER: `http://localhost:${port}` },
});
