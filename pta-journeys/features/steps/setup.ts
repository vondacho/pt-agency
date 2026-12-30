import { After, AfterAll, BeforeAll, setDefaultTimeout } from '@cucumber/cucumber';
import { ArtifactArchiver, configure, Duration } from '@serenity-js/core';
import { Photographer, TakePhotosOfFailures } from '@serenity-js/web';
import { type Browser, chromium } from 'playwright-core';
import { listening, nothingRefused } from '@pta/acceptance';
import { People } from '../../src/people.ts';
import { Platform } from '../../src/platform.ts';

setDefaultTimeout(120_000);

let platform: Platform | undefined;
let browser: Browser | undefined;
export let people: People;

BeforeAll({ timeout: 20 * 60_000 }, async () => {
  platform = await Platform.start();
  // PTA_CHROMIUM: a browser already there, instead of the one `npx playwright-core install chromium` gets
  browser = await chromium.launch({
    executablePath: process.env.PTA_CHROMIUM || undefined,
    args: ['--no-proxy-server', '--host-resolver-rules=MAP * ~NOTFOUND, EXCLUDE localhost, EXCLUDE *.localhost'],
  });
  people = new People(listening(browser));
  configure({
    actors: people,
    crew: [ArtifactArchiver.storingArtifactsAt('target/screenshots'), Photographer.whoWill(TakePhotosOfFailures)],
    // services really called, some for the first time since they started
    interactionTimeout: Duration.ofSeconds(20),
  });
});

// no page of the real platform needs what its policy refuses
After(nothingRefused);
After(() => people.forget());

AfterAll({ timeout: 60_000 }, async () => {
  await browser?.close();
  await platform?.stop();
});
