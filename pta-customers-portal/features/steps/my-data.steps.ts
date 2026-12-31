import { Then, When } from '@cucumber/cucumber';
import { Ensure, equals, includes, isPresent } from '@serenity-js/assertions';
import { actorCalled, actorInTheSpotlight, type Activity, Interaction, Wait } from '@serenity-js/core';
import { BrowseTheWeb, By, Click, Navigate, PageElement } from '@serenity-js/web';
import { strFromU8, unzipSync } from 'fflate';
import { readFile } from 'node:fs/promises';
import { Button, ThePage, TheRefusal } from './site.ts';

const they = (...activities: Activity[]) => actorInTheSpotlight().attemptsTo(...activities);
const Download = () => Button('Download my data');

/** What was downloaded: the page, its text as read, and the data. */
let file: { name: string; page: string; text: string; data: Record<string, any> };

const GetTheFile = (button: string) => Interaction.where('#actor downloads their data', async (actor) => {
  const page = await (await BrowseTheWeb.as(actor).currentPage() as unknown as { nativePage(): Promise<any> }).nativePage();
  const [download] = await Promise.all([page.waitForEvent('download'), page.getByRole('button', { name: button }).click()]);
  const inside = unzipSync(await readFile(await download.path()));
  const html = strFromU8(inside['my-data.html']);
  // opened as the client would, without the Internet
  const reader = await page.context().newPage();
  await reader.setContent(html);
  file = { name: download.suggestedFilename(), page: html, text: await reader.locator('body').innerText(), data: JSON.parse(strFromU8(inside['my-data.json'])) };
  await reader.close();
});

When(/^(\w+) downloads (?:his|her) data$/, async (person: string) => {
  await actorCalled(person).attemptsTo(Navigate.to('/me/profile'), Wait.until(PageElement.located(By.css('[data-my-data] button')).describedAs('the button to download'), isPresent()));
  const label = await PageElement.located(By.css('[data-my-data] button')).text().answeredBy(actorCalled(person));
  await they(GetTheFile(label));
});
When('Alice downloads her data from the closed account', () => actorCalled('Alice').attemptsTo(
  Navigate.to('/'), Wait.until(Download(), isPresent()), GetTheFile('Download my data')));
When('Alice asks for her data', () => actorCalled('Alice').attemptsTo(
  Navigate.to('/me/profile'), Wait.until(Download(), isPresent()), Click.on(Download())));

Then('she finds who she is, and her Unlimited pass', () => they(
  Ensure.that(file.name, includes('my-data-fabien-gerard-')),
  Ensure.that(file.text, includes('Alice Martin')),
  Ensure.that(file.text, includes('alice@example.ch')),
  Ensure.that(file.text, includes('Unlimited pass'))));
Then('she finds the sessions she took part in, and those to come', () => they(
  Ensure.that(file.text, includes('12 November 2026')),
  Ensure.that(file.text, includes('Came')),
  Ensure.that(file.data.sessions.length > 3, equals(true)),
  Ensure.that(file.text, includes('Bootcamp'))));
Then('she finds every version of her health answers, and her programme', () => they(
  Ensure.that(file.data.health.map((v: { version: number }) => v.version).join(), equals('2,1')),
  Ensure.that(file.text, includes('Do you feel pain in your chest')),
  Ensure.that(file.text, includes('I sit all day.')),
  Ensure.that(file.text, includes('Strong back, 6 weeks')),
  Ensure.that(file.text, includes('Goblet squat'))));
Then('the data file says the same as the page', () => they(
  Ensure.that(file.data.profile.email, equals('alice@example.ch')),
  Ensure.that(file.data.subscriptions[0].article, equals('Unlimited pass')),
  Ensure.that(file.data.programmes[0].title, equals('Strong back, 6 weeks'))));
Then('he finds his video course, what he paid for it, and when', () => they(
  Ensure.that(file.text, includes('Mobility at home, on video')),
  Ensure.that(file.text, includes('49.00')),
  Ensure.that(file.text, includes('1 December 2026')),
  Ensure.that(file.data.payments[0].amount, equals(49))));
Then('the page is in French', () => they(
  Ensure.that(file.page, includes('<html lang="fr">')),
  Ensure.that(file.text, includes('Vos données'))));
Then('she reads that both have notes about her, and how to ask for them', () => they(
  Ensure.that(file.text, includes('notes about you')),
  Ensure.that(file.text, includes('your coaches')),
  Ensure.that(file.text, includes('Ask'))));
Then('neither file holds a word of these notes', () => they(
  ...[file.page, JSON.stringify(file.data)].map((held) => Ensure.that(/lower back/i.test(held), equals(false)))));
Then('he reads nothing about notes', () => they(Ensure.that(file.text.includes('notes about you'), equals(false))));
Then('she gets no file, and is told to try again later', () => they(
  Wait.until(TheRefusal(), includes('Please try again later'))));
Then('she is offered her data first, health answers included', () => they(
  Ensure.that(Download(), isPresent()),
  Ensure.that(ThePage(), includes('health answers'))));
