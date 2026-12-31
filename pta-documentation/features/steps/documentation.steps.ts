import { After, AfterAll, Before, BeforeAll, Given, setDefaultTimeout, Then, When } from '@cucumber/cucumber';
import assert from 'node:assert/strict';
import { existsSync, mkdtempSync, rmSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { fileURLToPath, pathToFileURL } from 'node:url';
import { type Browser, type BrowserContextOptions, chromium, type Page } from 'playwright-core';
import type { Capability } from '../../src/capabilities.ts';
import { pages } from '../../src/pages.ts';
import { chapters, type Source } from '../../src/read.ts';
import { behind, write } from '../../src/site.ts';

setDefaultTimeout(30_000);
let browser: Browser;
BeforeAll(async () => { browser = await chromium.launch({ executablePath: process.env.PTA_CHROMIUM || undefined }); });
AfterAll(() => browser?.close());

let folder: string, sources: Source[], capabilities: Capability[], page: Page, asked: string[], refused: string, late: string[];
Before(() => { folder = mkdtempSync(join(tmpdir(), 'pta-documentation-')); sources = []; capabilities = []; refused = ''; late = []; });
After(async () => { await page?.context().close().catch(() => {}); rmSync(folder, { recursive: true, force: true }); });

const make = () => write(pages(chapters(sources, capabilities)), folder);
const at = (file: string) => pathToFileURL(join(folder, file)).href;
async function open(options: BrowserContextOptions = {}): Promise<void> {
  make();
  const context = await browser.newContext(options);
  asked = [];
  context.on('request', (request) => { if (!request.url().startsWith('file:')) asked.push(request.url()); });
  page = await context.newPage();
  await page.goto(at('index.html'));
}

const ON_THE_SITE = `Feature: Booking on the site
  Rule: A seat, or the waiting list
    Scenario: A free session
      When Alice books it
      Then she has a seat
    Scenario: A full session
      When Alice books it
      Then she is on the waiting list
`;
const IN_THE_SERVICE = `Feature: Keeping the bookings
  Scenario: Kept
    When Alice books
    Then it is kept
`;
const WHOLE = `Feature: The <whole> of it
  What it is for,
  on two lines.

  Background:
    Given a "business" & its clients

  Scenario: Under no rule
    Given these passes
      | pass  | sessions |
      | Large | 10       |
    Then all is well

  Rule: Prices follow the size
    Because they do.

    Background:
      Given prices

    Scenario Outline: The price of a pass
      When Alice buys the <size> one
      Then she pays <price>

      Examples:
        | size  | price |
        | small | 20    |
        | large | 150   |
`;

Given("clients book on the site, and the bookings' service keeps their bookings", () => {
  sources.push({ path: 'pta-customers-portal/features/book.feature', text: ON_THE_SITE }, { path: 'pta-booking/src/keep.feature', text: IN_THE_SERVICE });
  capabilities.push({ title: 'Booking sessions', about: 'A seat for everyone.', features: ['pta-customers-portal/features', 'pta-booking/src/keep.feature'] });
});
Given('both are placed under {string}', (title: string) => assert.equal(capabilities[0].title, title));
When('the documentation is made', async () => { try { await open(); } catch (e) { refused = (e as Error).message; } });
Then('its first page lists {string}, with {int} features and {int} scenarios', async (title: string, features: number, scenarios: number) => {
  assert.equal(refused, '');
  const row = page.locator('main tbody tr', { hasText: title });
  assert.deepEqual(await row.locator('.n').allTextContents(), [`${features}`, `${scenarios}`]);
});
Then('the page of {string} leads to both, and says where each happens', async (title: string) => {
  await page.getByRole('link', { name: title }).click();
  assert.deepEqual(await page.locator('main tbody .place').allTextContents(), ['The site', 'Service: bookings']);
  for (const feature of ['Booking on the site', 'Keeping the bookings']) {
    await page.locator('main').getByRole('link', { name: feature }).click();
    assert.equal(await page.locator('h1').textContent(), feature);
    await page.locator('.crumbs').getByRole('link', { name: title }).click();
  }
});

Given('a feature with an introduction, rules, a background, a table and examples', () => {
  sources.push({ path: 'pta-shopping/features/whole.feature', text: WHOLE });
  capabilities.push({ title: 'The shop', about: 'What is sold.', features: ['pta-shopping'] });
});
Then('its page shows all of them, in their order', async () => {
  assert.equal(refused, '');
  await page.goto(at('the-shop/the-whole-of-it.html'));
  assert.equal(await page.locator('h1').textContent(), 'The <whole> of it');
  assert.equal(await page.locator('main > .about').textContent(), 'What it is for, on two lines.');
  const words = (await page.locator('.parts').innerText()).replace(/\s+/g, ' ');
  let from = 0;
  for (const next of ['Before each scenario', 'Given a "business" & its clients', 'Under no rule', 'Given these passes', 'pass sessions', 'Large 10', 'Then all is well',
    'Rule Prices follow the size', 'Because they do.', 'Before each scenario', 'Given prices', 'The price of a pass', 'When Alice buys the size one', 'Then she pays price', 'Examples', 'size price', 'small 20', 'large 150']) {
    const found = words.indexOf(next, from);
    assert.ok(found >= 0, `"${next}" is missing, or not in its order: ${words}`);
    from = found + next.length;
  }
});
Then('it leads to the file it comes from', async () => {
  assert.match(await page.locator('.source a').getAttribute('href') ?? '', /^https:\/\/github\.com\/.*\/pta-shopping\/features\/whole\.feature$/);
});

When('a reader looks for {string} among all the scenarios', async (wanted: string) => {
  await open();
  await page.getByRole('link', { name: 'Scenarios' }).click();
  assert.equal(await page.locator('#scenarios tbody tr:visible').count(), 3);
  await page.getByLabel('Find').fill(wanted);
});
Then('only the scenarios that speak of it are left', async () => {
  assert.equal(await page.locator('output').textContent(), '2 scenarios');
  // one in its steps; both in their rule, "A seat, or the waiting list"
  assert.deepEqual(await page.locator('#scenarios tbody tr:visible td:first-child').allTextContents(), ['A free session', 'A full session']);
});

When('it is opened on a computer that is offline', () => open({ offline: true }));
Then('every link leads to a page that is there, and nothing was asked from the Internet', async () => {
  const seen = new Set<string>(), next = [page.url()];
  while (next.length) {
    const url = next.pop()!;
    if (seen.has(url)) continue;
    seen.add(url);
    assert.ok(existsSync(fileURLToPath(url)), `${url} is not there`);
    await page.goto(url);
    const links = await page.locator('a[href]').evaluateAll((all) => all.map((a) => (a as HTMLAnchorElement).href));
    for (const link of links.filter((l) => l.startsWith('file:'))) {
      const [file, anchor] = link.split('#');
      if (anchor && file === url) assert.equal(await page.locator(`[id="${anchor}"]`).count(), 1, link);
      next.push(file);
    }
  }
  // three lists, a capability, two features
  assert.equal(seen.size, 6);
  assert.deepEqual(asked, []);
});

When('it is opened on a phone', () => open({ viewport: { width: 390, height: 844 }, isMobile: true, hasTouch: true }));
Then('every page fits its screen', async () => {
  for (const file of ['index.html', 'features.html', 'scenarios.html', 'the-shop/index.html', 'the-shop/the-whole-of-it.html']) {
    await page.goto(at(file));
    assert.ok(await page.evaluate(() => document.documentElement.scrollWidth <= 390), `${file} is wider than the phone`);
  }
});

Given('a feature that is under no capability', () => { sources.push({ path: 'pta-booking/src/keep.feature', text: IN_THE_SERVICE }); });
Given('a capability names a feature that no longer exists', () => { capabilities.push({ title: 'Booking sessions', about: '', features: ['pta-booking/src/keep.feature'] }); });
Then('it is refused, and the feature is named', () => assert.match(refused, /pta-booking\/src\/keep\.feature/));

Given('the documentation was made', () => {
  sources.push({ path: 'pta-booking/src/keep.feature', text: IN_THE_SERVICE });
  capabilities.push({ title: 'Booking sessions', about: '', features: ['pta-booking'] });
  make();
});
const check = () => { late = behind(pages(chapters(sources, capabilities)), folder); };
When('a scenario changes, and the documentation is checked', () => { sources[0].text = IN_THE_SERVICE.replace('it is kept', 'it is kept for good'); check(); });
Then('the pages that are behind are named', () => assert.deepEqual(late, ['booking-sessions/keeping-the-bookings.html', 'scenarios.html']));
When('the documentation is checked', check);
Then('nothing is behind', () => assert.deepEqual(late, []));
