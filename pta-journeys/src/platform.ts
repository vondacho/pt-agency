import { type ChildProcess, spawn } from 'node:child_process';
import { mkdirSync, openSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import { forgetTheApps } from './authenticator.ts';
import { StripePlayed, STRIPE_URL } from './stripe-played.ts';

const ROOT = fileURLToPath(new URL('../../', import.meta.url));
const LOG = fileURLToPath(new URL('../target/platform.log', import.meta.url));

/**
 * The whole platform on this machine, as scripts/dev-all.sh starts it: the services, their database and events, the
 * sign-in, the mailbox and the portals. New each time, with the development's people and sessions.
 */
export class Platform {
  private constructor(private readonly script: ChildProcess | null, private readonly stripe: StripePlayed) {}

  /** PTA_JOURNEYS_RUNNING=true: it runs already (npm run platform), only Stripe is played from here. */
  static async start(): Promise<Platform> {
    const stripe = await StripePlayed.start();
    if (process.env.PTA_JOURNEYS_RUNNING === 'true') return new Platform(null, stripe);
    const script = startScript();
    const platform = new Platform(script, stripe);
    try {
      await untilReady(script);
      return platform;
    } catch (failure) {
      await platform.stop();
      throw failure;
    }
  }

  async stop(): Promise<void> {
    await this.stripe.stop();
    if (this.script?.pid && this.script.exitCode === null) {
      const gone = new Promise((resolve) => this.script!.once('exit', resolve));
      // the script and all it started, as Ctrl-C does
      process.kill(-this.script.pid, 'SIGTERM');
      await Promise.race([gone, new Promise((resolve) => setTimeout(resolve, 30_000))]);
    }
  }
}

function startScript(): ChildProcess {
  mkdirSync(fileURLToPath(new URL('../target/', import.meta.url)), { recursive: true });
  forgetTheApps();
  const log = openSync(LOG, 'w');
  return spawn('scripts/dev-all.sh', {
    cwd: ROOT, detached: true, stdio: ['ignore', log, log],
    env: {
      ...process.env,
      PTA_PORTALS_BUILT: 'true',
      // the contracts are written there, not over the ones in doc/
      QUARKUS_SMALLRYE_OPENAPI_STORE_SCHEMA_DIRECTORY: 'target/openapi-dev',
      PTA_STRIPE_API_URL: STRIPE_URL,
      // no real one: it goes no further than the stand-in
      STRIPE_SECRET_KEY: 'sk_test_played',
    },
  });
}

/** The console is the last to start. */
async function untilReady(script: ChildProcess): Promise<void> {
  const until = Date.now() + 15 * 60_000;
  while (Date.now() < until) {
    if (script.exitCode !== null) throw new Error(`The platform did not start: see ${LOG}`);
    if (await fetch('http://localhost:8088/', { redirect: 'manual' }).then((answer) => answer.status < 500, () => false)) return;
    await new Promise((resolve) => setTimeout(resolve, 2000));
  }
  throw new Error(`The platform is not ready after 15 minutes: see ${LOG}`);
}

// npm run platform: started once, for the journeys being written
if (process.argv[1] === fileURLToPath(import.meta.url)) {
  const script = startScript();
  const stop = () => process.kill(-script.pid!, 'SIGTERM');
  process.on('SIGINT', stop);
  process.on('SIGTERM', stop);
  script.once('exit', (code) => process.exit(code ?? 0));
  await untilReady(script);
  console.log('The platform is ready: PTA_JOURNEYS_RUNNING=true npm run journeys -w pta-journeys. Ctrl-C stops it.');
}
