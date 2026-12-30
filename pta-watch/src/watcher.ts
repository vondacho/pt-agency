import { type Check, database, events, looked, mailbox, pods } from './checks.ts';
import type { Settings } from './settings.ts';
import { type Case, type News, Told } from './told.ts';
import { mail, type Message, phone, type Way } from './ways.ts';

const MINUTE = 60_000, HOUR = 60 * MINUTE, DAY = 24 * HOUR;
/** Without a look for that long, or without a way to tell, the watcher no longer watches. */
const TOO_LONG = 10 * MINUTE;

export type Say = (line: string) => void;

/** Looks at everything once a minute, and tells the operator what is worth it. */
export class Watcher {
  private told = new Told();
  private lastLook: Date;
  /** what the weekly e-mail covers */
  private from: Date;

  constructor(private checks: Check[], private ways: { mail: Way; phone: Way },
    private settings: Pick<Settings, 'playbook' | 'timeZone'>, private clock: () => Date, private say: Say) {
    this.lastLook = this.from = clock();
  }

  async look(): Promise<void> {
    const now = this.clock();
    const all = await Promise.all(this.checks.map((check) => looked(check, now, (why) => this.say(`cannot look at ${why}`))));
    const news = this.told.look(now, all);
    if (news.begun.length + news.lasting.length + news.over.length) {
      const message = this.alert(news, now);
      this.say(message.text.replaceAll('\n', ' '));
      for (const way of Object.values(this.ways)) way.add(message, now);
    }
    if (monday(now) > monday(this.lastLook)) {
      this.ways.mail.add(this.weekly(now), now);
      this.from = now;
    }
    this.lastLook = now;
    await this.send();
  }

  /** Whether it has looked lately. */
  looks(): boolean {
    return this.clock().getTime() - this.lastLook.getTime() <= TOO_LONG;
  }

  /** Whether it looks, and the operator can be told, one way or the other. */
  alive(): boolean {
    const blocked = Object.values(this.ways).map((way) => way.blockedSince());
    const mute = blocked.every((since) => since && this.clock().getTime() - since.getTime() > TOO_LONG);
    return this.looks() && !mute;
  }

  /** Tells the operator that they would be told. */
  async test(): Promise<string[]> {
    const message = { title: 'Operhythm: a test', text: 'This is how an alert comes. Nothing is wrong.', urgent: true };
    for (const way of Object.values(this.ways)) way.add(message, this.clock());
    return this.send();
  }

  private async send(): Promise<string[]> {
    const said = await Promise.all(Object.values(this.ways).map(async (way) => {
      const why = await way.send();
      return why && `the ${way.name} does not leave: ${why}`;
    }));
    const failed = said.filter((line) => line !== undefined && line !== '') as string[];
    failed.forEach(this.say);
    return failed;
  }

  private alert({ begun, lasting, over }: News, now: Date): Message {
    const wrong = [...begun, ...lasting];
    const lines = [
      ...begun.map((c) => `${capital(c.what)}, since ${this.at(c.since)}.\nWhat to do: ${c.todo}`),
      ...lasting.map((c) => `Still: ${c.what}, since ${this.at(c.since)}.\nWhat to do: ${c.todo}`),
      ...over.map((c) => `Over: ${c.what}. It lasted ${lasted(c, now)}.`),
    ];
    if (wrong.length) lines.push(`More: ${this.settings.playbook}`);
    const title = wrong.length > 1 ? `${wrong.length} things are wrong` : wrong.length ? capital(wrong[0].what) : over.length > 1 ? `${over.length} things are over` : `over: ${over[0].what}`;
    return { title: `Operhythm: ${title}`, text: lines.join('\n\n'), urgent: wrong.length > 0 };
  }

  private weekly(now: Date): Message {
    const history = this.told.history;
    this.told.history = this.told.open();
    const lines = [
      `Watched since ${this.at(this.from)}.`,
      ...this.checks.flatMap((check) => check.week?.((date) => this.at(date)) ?? []),
      history.length ? `What was wrong meanwhile:\n${history.map((c) => `- ${c.what}, on ${this.at(c.since)}, for ${lasted(c, now)}${c.over ? '' : ': it still is'}`).join('\n')}`
        : 'Nothing was wrong meanwhile.',
    ];
    return { title: `Operhythm: the week, ${this.told.open().length ? 'something is wrong' : 'all is well'}`, text: lines.join('\n\n'), urgent: false };
  }

  private at(date: Date): string {
    return new Intl.DateTimeFormat('en-GB', { weekday: 'long', day: 'numeric', month: 'long', hour: '2-digit', minute: '2-digit', timeZone: this.settings.timeZone })
      .format(date).replace(',', '');
  }
}

/** The {@code extensions} are watched like the rest: one that fails or says nothing changes nothing for the others. */
export function watcher(settings: Settings, clock: () => Date = () => new Date(), say: Say = () => {}, extensions: Check[] = []): Watcher {
  return new Watcher(
    [pods(settings.cluster), events(settings.nats), database(settings.database), mailbox(settings.mail, (why) => say(`refused by ${why}`)), ...extensions],
    { mail: mail(settings.mail, settings.to), phone: phone(settings.ntfy, settings.playbook) }, settings, clock, say);
}

/** How many Mondays, 7:00 UTC, have passed. */
function monday(date: Date): number {
  // 1970-01-05 was one
  return Math.floor((date.getTime() - 4 * DAY - 7 * HOUR) / (7 * DAY));
}

function capital(text: string): string {
  // the services' names stay as they are
  return text.startsWith('pta-') ? text : text[0].toUpperCase() + text.slice(1);
}

export function lasted(c: Pick<Case, 'since' | 'over'>, now: Date): string {
  const minutes = Math.max(1, Math.round(((c.over ?? now).getTime() - c.since.getTime()) / MINUTE));
  const [count, unit] = minutes < 120 ? [minutes, 'minute'] : minutes < 48 * 60 ? [Math.round(minutes / 60), 'hour'] : [Math.round(minutes / 1440), 'day'];
  return `${count} ${unit}${count > 1 ? 's' : ''}`;
}
