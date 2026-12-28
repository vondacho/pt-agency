#!/usr/bin/env node
// Runs a portal's scenarios (features/) in a browser, on a computer and on a phone at once, each with services of its
// own. Usage, from the portal's folder, once built (npm run build:webui): pta-acceptance [cucumber's options, e.g.
// --name 'the rest of a series'].
import { spawn } from 'node:child_process';
import { mkdirSync, readFileSync } from 'node:fs';
import { createRequire } from 'node:module';
import { dirname, join } from 'node:path';

const require = createRequire(import.meta.url);
const cucumber = join(dirname(require.resolve('@cucumber/cucumber/package.json')), 'bin', 'cucumber.js');
const { name } = JSON.parse(readFileSync('package.json', 'utf8'));
mkdirSync('target/cucumber', { recursive: true });

const run = (device) => new Promise((resolve) => {
  const child = spawn(process.execPath, [
    '--import', 'tsx', cucumber, 'features/**/*.feature', '--import', 'features/steps/**/*.ts', '--strict',
    '--format', 'progress', '--format', `html:target/cucumber/${name}-${device}.html`,
    // tells Serenity/JS where scenarios end: everyone gets a new browser in the next one
    '--format', `@serenity-js/cucumber:target/cucumber/${name}-${device}.txt`, ...process.argv.slice(2),
    // UTC: the planning's days are the same for the browser, the portal and Microcks
  ], { stdio: ['ignore', 'pipe', 'pipe'], env: { ...process.env, PTA_DEVICE: device, TZ: 'UTC' } });
  let output = '';
  child.stdout.on('data', (d) => { output += d; });
  child.stderr.on('data', (d) => { output += d; });
  child.on('close', (code) => {
    // the portal warns of the services not played: worth reading only when a scenario failed
    if (code === 0) output = output.replace(/\d{4}-\d\d-\d\dT[\d:.]+Z WARN .*\n?/g, '');
    console.log(`\n${name}, on a ${device}\n${output}`);
    resolve(code === 0);
  });
});

const passed = await Promise.all(['computer', 'phone'].map(run));
process.exit(passed.every(Boolean) ? 0 : 1);
