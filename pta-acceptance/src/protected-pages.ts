import { After, Given, Then, When } from '@cucumber/cucumber';
import { actorCalled, actorInTheSpotlight } from '@serenity-js/core';
import { BrowseTheWebWithPlaywright, type PlaywrightPage } from '@serenity-js/playwright';
import type { Page } from 'playwright-core';
import { ELSEWHERE_HOST } from './other-sites.ts';
import { nothingRefused, refusals } from './refusals.ts';

// What every portal's pages keep to (features/pages/protected-pages.feature of each), imported by its steps. With it,
// any scenario fails whose page tried what its own policy refuses: what the pages need is allowed, and nothing more.

const pageOf = async (actor: { abilityTo: ReturnType<typeof actorInTheSpotlight>['abilityTo'] }): Promise<Page> =>
  (await (actor.abilityTo(BrowseTheWebWithPlaywright).currentPage() as Promise<PlaywrightPage>)).nativePage();

const refusedFor = (directive: string) => {
  const refused = refusals();
  if (!refused.some((message) => message.includes(directive))) throw new Error(`nothing refused for ${directive}: ${refused.join('\n') || 'silence'}`);
};

After(nothingRefused);

const shown = (page: Page) => page.locator('app-root main').first().waitFor();

When(/^another site shows .+ inside its own page, to (\w+)$/, async (person: string) => {
  const page = await pageOf(actorCalled(person));
  await page.goto(`http://${ELSEWHERE_HOST}/`);
});
Then('the browser shows nothing of it there', async () => {
  const page = await pageOf(actorInTheSpotlight());
  const frame = page.frames()[1];
  if (await frame.locator('app-root').count()) throw new Error('the page is shown inside another site');
  refusedFor('frame-ancestors');
});

Given(/^a script was slipped into the page (\w+) opens$/, async (person: string) => {
  const page = await pageOf(actorCalled(person));
  await page.route('**/', async (route) => {
    const response = await route.fetch();
    const slipped = '<script>window.slipped = true</script><img src="data:," alt="" onerror="window.slipped = true">';
    await route.fulfill({ response, body: (await response.text()).replace('<app-root>', `${slipped}<app-root>`) });
  });
  await page.goto('/');
  await shown(page);
});
Then('the browser does not run it', async () => {
  const page = await pageOf(actorInTheSpotlight());
  // as text: this side has no window
  if (await page.evaluate('window.slipped')) throw new Error('the script slipped into the page ran');
  refusedFor('script-src');
});

When(/^(\w+), who chose the dark mode, opens the page$/, async (person: string) => {
  const page = await pageOf(actorCalled(person));
  await page.addInitScript({ content: "try { localStorage.setItem('pta-theme', 'dark') } catch {}" });
  await page.goto('/', { waitUntil: 'networkidle' });
  await shown(page);
});
Then('the page is dark, and drawn with its own styles', async () => {
  const page = await pageOf(actorInTheSpotlight());
  const [theme, scheme] = await page.evaluate("[document.documentElement.dataset.theme, getComputedStyle(document.documentElement).colorScheme]") as string[];
  if (theme !== 'dark' || scheme !== 'dark') throw new Error(`the page is ${theme}, drawn as ${scheme}`);
});
Then('the browser refused nothing it needs', nothingRefused);
