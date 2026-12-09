#!/usr/bin/env node
// A portal in development: its server (tsx watch, restarted on change) in front of the Angular dev server (live
// reload), as Quinoa did. Usage, from the portal's folder: pta-portal-dev <Angular dev server port>.
import { spawn } from 'node:child_process';
import { existsSync } from 'node:fs';

const port = process.argv[2] ?? '4200';
const children = [];

function run(command, args, env = {}) {
  const child = spawn(command, args, { stdio: 'inherit', env: { ...process.env, ...env } });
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

if (!existsSync('webui/node_modules')) {
  console.log('Installing the SPA\'s packages (webui)...');
  const install = spawn('npm', ['--prefix', 'webui', 'ci'], { stdio: 'inherit' });
  await new Promise((resolve, reject) => install.on('exit', (c) => (c === 0 ? resolve() : reject(new Error(`npm ci: ${c}`)))));
}
run('npm', ['--prefix', 'webui', 'run', 'start', '--', '--port', port, '--host', 'localhost']);
run('tsx', ['watch', '--clear-screen=false', 'src/main.ts'], {
  NODE_ENV: 'development',
  PTA_DEV_SERVER: `http://localhost:${port}`,
});
