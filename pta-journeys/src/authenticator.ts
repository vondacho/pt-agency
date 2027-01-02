import { createHmac } from 'node:crypto';

/** The codes of an authenticator app (RFC 6238): 6 digits, every 30 seconds, from the key the sign-in pages show. */
export class Authenticator {
  private readonly key: Buffer;
  private last?: string;

  constructor(shown: string) {
    const bits = [...shown.replace(/[\s=]/g, '')].map((c) => 'ABCDEFGHIJKLMNOPQRSTUVWXYZ234567'.indexOf(c).toString(2).padStart(5, '0')).join('');
    this.key = Buffer.from(bits.match(/.{8}/g)!.map((byte) => parseInt(byte, 2)));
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
