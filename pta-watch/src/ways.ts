import { transport } from './checks.ts';
import type { Settings } from './settings.ts';

export interface Message { title: string; text: string; urgent: boolean }

/** A way to the operator, which keeps what it could not deliver, for the next time. */
export class Way {
  private waiting: { message: Message; since: Date }[] = [];

  constructor(readonly name: string, private deliver: (message: Message) => Promise<void>) {}

  add(message: Message, now: Date): void {
    this.waiting.push({ message, since: now });
    // a way closed for weeks: the oldest are of no use
    if (this.waiting.length > 50) this.waiting.shift();
  }

  /** Delivers what waits, in order; says why it could not. */
  async send(): Promise<string | undefined> {
    while (this.waiting.length) {
      try {
        await this.deliver(this.waiting[0].message);
      } catch (e) {
        return (e as Error).message;
      }
      this.waiting.shift();
    }
  }

  /** Since when something waits. */
  blockedSince(): Date | undefined {
    return this.waiting[0]?.since;
  }
}

export function mail(settings: Settings['mail'], to: string): Way {
  return new Way('e-mail', async ({ title, text }) => {
    const mail = transport(settings);
    try {
      await mail.sendMail({ from: settings.from, to, subject: title, text });
    } finally {
      mail.close();
    }
  });
}

export function phone({ url, topic }: Settings['ntfy'], click: string): Way {
  return new Way('notification', async ({ title, text, urgent }) => {
    const response = await fetch(url, {
      method: 'POST', signal: AbortSignal.timeout(10_000),
      body: JSON.stringify({ topic, title, message: text, priority: urgent ? 5 : 3, tags: [urgent ? 'rotating_light' : 'white_check_mark'], click }),
    });
    if (!response.ok) throw new Error(`ntfy answers ${response.status}`);
  });
}
