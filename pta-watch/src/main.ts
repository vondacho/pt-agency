import { createServer } from 'node:http';
import { extensions } from './extensions/index.ts';
import { settings } from './settings.ts';
import { watcher } from './watcher.ts';

const say = (line: string) => console.log(`${new Date().toISOString()} ${line}`);
const set = settings(process.env);
const watch = watcher(set, undefined, say, extensions(process.env.PTA_WATCH_EXTENSIONS, set));

if (process.argv[2] === 'test') {
  // kubectl exec deploy/pta-watch -- node dist/watch.mjs test
  const failed = await watch.test();
  if (!failed.length) say('sent, by e-mail and to the phone');
  process.exit(failed.length ? 1 : 0);
}

/** Yes or no, and nothing else: /alive is public. */
function serve(port: number, pages: Record<string, () => boolean>): void {
  createServer((request, response) => {
    const page = pages[request.url!.split('?')[0]];
    response.writeHead(page ? (page() ? 200 : 503) : 404, { 'content-type': 'text/plain', 'cache-control': 'no-store' }).end();
  }).listen(port);
}
serve(Number(process.env.PORT || 8080), { '/alive': () => watch.alive() });
// stuck, it is restarted; not when the mailbox or ntfy fail, which a restart does not mend
serve(Number(process.env.PTA_MANAGEMENT_PORT || 9000), { '/q/health/started': () => true, '/q/health/ready': () => true, '/q/health/live': () => watch.looks() });

let looking = false;
async function look(): Promise<void> {
  if (looking) return;
  looking = true;
  try {
    await watch.look();
  } catch (e) {
    say(`the look failed: ${(e as Error).stack}`);
  } finally {
    looking = false;
  }
}
setInterval(look, 60_000);
say('watching');
await look();
for (const signal of ['SIGTERM', 'SIGINT'] as const) process.on(signal, () => process.exit(0));
