import { createHmac } from 'node:crypto';
import { mkdirSync, readFileSync, rmSync, writeFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';

/** The codes of an authenticator app (RFC 6238): 6 digits, every 30 seconds, from the key the sign-in pages show. */
export class Authenticator {
  private readonly key: Buffer;
  private last?: string;

  constructor(shown: string) {
    const bits = [...shown.replace(/[\s=]/g, '')].map((c) => 'ABCDEFGHIJKLMNOPQRSTUVWXYZ234567'.indexOf(c).toString(2).padStart(5, '0')).join('');
    this.key = Buffer.from(bits.match(/.{8}/g)!.map((byte) => parseInt(byte, 2)));
  }

  /** The one which proves that the app has the key; adding it does not use the code up. */
  first(): string {
    return this.at(Date.now());
  }

  /** A code which has not been given yet: the sign-in takes each once, so this may wait for the next one. */
  async code(): Promise<string> {
    while (this.at(Date.now()) === this.last) await new Promise((later) => setTimeout(later, 250));
    return this.last = this.at(Date.now());
  }

  /** One the sign-in cannot take, at this moment or the next. */
  wrong(): string {
    const right = [-1, 0, 1].map((step) => this.at(Date.now() + step * 30_000));
    return ['000000', '111111', '222222', '333333'].find((code) => !right.includes(code))!;
  }

  private at(time: number): string {
    const moment = Buffer.alloc(8);
    moment.writeBigUInt64BE(BigInt(Math.floor(time / 30_000)));
    const hash = createHmac('sha1', this.key).update(moment).digest();
    return String((hash.readUInt32BE(hash[19] & 15) & 0x7fffffff) % 1_000_000).padStart(6, '0');
  }
}

/** Whose app has which key, for as long as the platform runs: `npm run platform` may serve several runs of the journeys. */
const KEYS = fileURLToPath(new URL('../target/authenticators.json', import.meta.url));
const apps = new Map<string, Authenticator>();

const kept = (): Record<string, string> => {
  try {
    return JSON.parse(readFileSync(KEYS, 'utf8'));
  } catch {
    return {};
  }
};

/** The app on this person's phone; none: they have not added their account to it. */
export function appOf(email: string): Authenticator | undefined {
  const key = kept()[email];
  if (!apps.has(email) && key) apps.set(email, new Authenticator(key));
  return apps.get(email);
}

/** They add their account to their app, with the key the sign-in pages show. */
export function addToTheApp(email: string, key: string): Authenticator {
  mkdirSync(fileURLToPath(new URL('.', new URL(KEYS, 'file:'))), { recursive: true });
  writeFileSync(KEYS, JSON.stringify({ ...kept(), [email]: key }));
  const app = new Authenticator(key);
  apps.set(email, app);
  return app;
}

/** Their phone is lost, or the account taken out of the app. */
export function loseTheApp(email: string): void {
  const { [email]: _, ...others } = kept();
  writeFileSync(KEYS, JSON.stringify(others));
  apps.delete(email);
}

/** A new platform: nobody has one. */
export function forgetTheApps(): void {
  rmSync(KEYS, { force: true });
  apps.clear();
}
