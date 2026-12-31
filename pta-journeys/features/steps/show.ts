import { After, AfterAll, AfterStep, Before, BeforeAll, BeforeStep, Status } from '@cucumber/cucumber';
import { type Actor, actorInTheSpotlight, type Answerable, Interaction } from '@serenity-js/core';
import type { PlaywrightPage } from '@serenity-js/playwright';
import { Page, type PageElement } from '@serenity-js/web';
import { rmSync } from 'node:fs';
import type { Locator } from 'playwright-core';
import { makePresentation, makeSite } from '../../presentation/make.ts';
import { Album } from '../../src/album.ts';
import { theMail } from '../../src/mailbox.ts';
import { personCalled, roleOf } from '../../src/people.ts';
import { people } from './setup.ts';

/**
 * What the journeys show, for the presentation (presentation/): each step leaves at least a picture, of the screen of
 * whoever acted. By itself, at its end; or those the step asks for, at the moments that matter.
 */
const PRESENTATION = 'target/operhythm-journeys.html';
/** The same as many small files, to put on a web server. */
const SITE = 'target/operhythm-journeys-site';
let album: Album;
let looking = true;

const picture = async (actor: Actor, options?: Parameters<Album['picture']>[2]) => {
  if (!looking) return;
  const page = await actor.answer(Page.current()) as PlaywrightPage;
  await album.picture(await page.nativePage(), { who: actor.name, role: roleOf(actor.name) }, options);
};

const native = async (actor: Actor, element: Answerable<PageElement>) => (await actor.answer(element) as PageElement<Locator>).nativeElement();

export const Show = {
  /** The screen, now, instead of at the end of the step; from an element down, if one is given. */
  now: (moment?: string, from?: Answerable<PageElement>) => Interaction.where(`#actor shows: ${moment ?? 'the screen'}`, async (actor) =>
    picture(actor as Actor, { moment, inView: from && await native(actor as Actor, from) })),
  /** The same, with a line around what matters. */
  the: (element: Answerable<PageElement>, moment?: string) => Interaction.where('#actor shows what matters', async (actor) =>
    picture(actor as Actor, { moment, outlined: await native(actor as Actor, element) })),
};

/** They read an e-mail, and it is shown: what the expression's first group holds. */
export async function reads(firstName: string, wanted: RegExp, seconds?: number): Promise<string> {
  const { found, mail } = await theMail(personCalled(firstName).email, wanted, seconds);
  if (looking) await album.mail(people.browser, { who: firstName, role: roleOf(firstName) }, mail);
  return found;
}

/** What another journey shows already: done, without a picture. */
export async function unseen(does: () => Promise<unknown>): Promise<void> {
  looking = false;
  try {
    await does();
  } finally {
    looking = true;
  }
}

BeforeAll(() => {
  rmSync(PRESENTATION, { force: true });
  rmSync(SITE, { recursive: true, force: true });
  album = new Album('target/album');
});
Before(({ pickle, gherkinDocument: { feature } }) => {
  // its own, or its feature's
  const { scenario } = feature!.children.find((child) => child.scenario && pickle.astNodeIds.includes(child.scenario.id)) ?? {};
  album.begin({ title: pickle.name, introduction: (scenario?.description || feature!.description).replace(/\s+/g, ' ').trim() });
});
BeforeStep(({ pickleStep }) => album.sentence(pickleStep.text));
AfterStep(async ({ result }) => {
  if (result.status === Status.PASSED && !album.taken) await picture(actorInTheSpotlight());
});
After(({ result }) => album.end(result?.status === Status.PASSED));
AfterAll(async () => {
  if (await makePresentation(album.folder, PRESENTATION) && await makeSite(album.folder, SITE)) {
    console.log(`\nThe presentation: pta-journeys/${PRESENTATION}, and as a site: pta-journeys/${SITE}`);
  }
});
