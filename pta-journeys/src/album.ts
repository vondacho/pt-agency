import { mkdirSync, readFileSync, rmSync, writeFileSync } from 'node:fs';
import { join } from 'node:path';
import type { Browser, Locator, Page } from 'playwright-core';
import { drawn, type Mail, subjectOf } from './mailbox.ts';

/** What a journey leaves to be shown: its sentences, each with what whoever acted had on their screen. */
export interface Story {
  title: string;
  introduction: string;
  passed: boolean;
  sentences: Sentence[];
}
export interface Sentence { text: string; pictures: Picture[] }
export interface Picture { file: string; who: string; role: string; place: Place; moment?: string }
export type Place = 'site' | 'office' | 'workspace' | 'console' | 'signIn' | 'payment' | 'mail' | 'other';
export interface Somebody { who: string; role: string }

const PLACES: Record<string, Place> = { 8081: 'site', 8085: 'office', 8087: 'workspace', 8088: 'console', 8180: 'signIn', 8095: 'payment' };

/** The pictures and the sentences of the journeys, in a folder: album.json and one file a picture. */
export class Album {
  private readonly stories: Story[] = [];
  private pictures = 0;
  /** the last e-mail shown, as a page */
  lastMail = '';

  constructor(readonly folder: string) {
    // a new run, a new album
    rmSync(folder, { recursive: true, force: true });
    mkdirSync(folder, { recursive: true });
  }

  static read(folder: string): Story[] {
    return JSON.parse(readFileSync(join(folder, 'album.json'), 'utf8'));
  }

  begin(story: { title: string; introduction: string }): void {
    this.stories.push({ ...story, passed: false, sentences: [] });
  }

  /** What follows is a picture of this. */
  sentence(text: string): void {
    this.stories.at(-1)!.sentences.push({ text, pictures: [] });
  }

  /** How many pictures the sentence has so far. */
  get taken(): number {
    return this.stories.at(-1)?.sentences.at(-1)?.pictures.length ?? 0;
  }

  /** What is on somebody's screen, once it has settled. */
  async picture(page: Page, whose: Somebody, { moment, outlined, inView }: { moment?: string; outlined?: Locator; inView?: Locator } = {}): Promise<void> {
    await settled(page);
    await inView?.first().evaluate((shown) => shown.scrollIntoView({ block: 'start', behavior: 'instant' }));
    const undo = outlined && await outline(outlined);
    const image = await page.screenshot({ type: 'jpeg', quality: 82, animations: 'disabled', scale: 'device' });
    await undo?.();
    this.keep(image, { ...whose, place: PLACES[new URL(page.url()).port] ?? 'other', moment });
  }

  /** An e-mail, as whoever got it reads it. */
  async mail(browser: Browser, whose: Somebody, mail: Mail): Promise<void> {
    const context = await browser.newContext({ viewport: { width: 1280, height: 800 }, deviceScaleFactor: 2 });
    try {
      const page = await context.newPage();
      this.lastMail = drawn(mail);
      await page.setContent(this.lastMail);
      await settled(page);
      this.keep(await page.screenshot({ type: 'jpeg', quality: 82 }), { ...whose, place: 'mail', moment: subjectOf(mail) });
    } finally {
      await context.close();
    }
  }

  end(passed: boolean): void {
    this.stories.at(-1)!.passed = passed;
    writeFileSync(join(this.folder, 'album.json'), JSON.stringify(this.stories, null, 2));
  }

  private keep(image: Buffer, picture: Omit<Picture, 'file'>): void {
    const file = `${String(++this.pictures).padStart(3, '0')}.jpg`;
    writeFileSync(join(this.folder, file), image);
    this.stories.at(-1)!.sentences.at(-1)!.pictures.push({ file, ...picture });
  }
}

/** The fonts and the pictures are there, and nothing is being loaded; at most a few seconds. */
async function settled(page: Page): Promise<void> {
  await page.waitForLoadState('networkidle', { timeout: 4000 }).catch(() => {});
  await page.evaluate(async () => {
    await document.fonts.ready;
    const near = [...document.images].filter((img) => { const box = img.getBoundingClientRect(); return box.bottom > 0 && box.top < innerHeight; });
    await Promise.race([Promise.all(near.map((img) => img.decode().catch(() => {}))), new Promise((late) => setTimeout(late, 2000))]);
  }).catch(() => {});
}

/** Shows an element, with a line around it; what it gives back takes the line away. */
async function outline(element: Locator): Promise<() => Promise<void>> {
  const all = element.first();
  await all.evaluate((shown) => {
    shown.scrollIntoView({ block: 'center', behavior: 'instant' });
    const box = shown.getBoundingClientRect(), ring = document.createElement('div');
    ring.dataset.ring = '';
    ring.style.cssText = `position:fixed;z-index:2147483647;pointer-events:none;box-sizing:border-box;border:3px solid #ff8a00;border-radius:12px;box-shadow:0 0 0 4px #ff8a0040;`
      + `left:${box.left - 8}px;top:${box.top - 8}px;width:${box.width + 16}px;height:${box.height + 16}px`;
    // an open dialog hides whatever is not in it
    (shown.closest('dialog[open]') ?? document.body).append(ring);
  });
  return () => all.page().evaluate(() => document.querySelectorAll('[data-ring]').forEach((ring) => ring.remove()));
}
