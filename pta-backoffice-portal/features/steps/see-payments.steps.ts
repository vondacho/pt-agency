import { type DataTable, Given, Then, When } from '@cucumber/cucumber';
import { Ensure, equals, includes, isPresent, not } from '@serenity-js/assertions';
import { type Activity, actorCalled, actorInTheSpotlight, Task, Wait } from '@serenity-js/core';
import { By, Click, Navigate, PageElement, PageElements, Text } from '@serenity-js/web';
import { payments } from './setup.ts';

const they = (...activities: Activity[]) => actorInTheSpotlight().attemptsTo(...activities);
const Part = (css: string, what: string) => PageElement.located(By.css(css)).describedAs(what);
const List = () => Part('[data-payments]', 'the payments received');
const Column = (n: number, what: string) =>
  Text.ofAll(PageElements.located(By.css(`[data-payments] tbody td:nth-child(${n})`))).describedAs(what)
    .as((texts) => texts.map((text) => text.replace(/\s+/g, ' ').trim()));

/** What a column of the table says, without the time of the day. */
const Says = (n: number, what: string, expected: string[]) =>
  Wait.until(Column(n, what).as((texts) => texts.map((text) => text.replace(/,? \d\d:\d\d( [AP]M)?/g, ''))), equals(expected));

When(/^(Fabien|Dana) looks at the payments$/, (who: string) => actorCalled(who).attemptsTo(
  Task.where('#actor looks at the payments', Navigate.to('/payments'), Wait.until(Part('main .panel', 'how the business is paid'), isPresent()))));
Given('nobody has paid online yet', () => payments('none'));
Given('the payments cannot be read', () => payments('unreadable'));

Then('he sees what was paid:', (table: DataTable) => {
  const column = (name: string) => table.hashes().map((row) => row[name]);
  return they(
    Says(1, 'when it was paid', column('paid')),
    Says(2, 'who paid', column('by')),
    Says(3, 'what for', column('for')),
    Says(4, 'how much', column('amount')),
    Says(5, 'what became of it', column('state')),
  );
});
When('he opens the client who paid for the group card', () => they(
  Click.on(Part('[data-payments] tbody tr:first-child a', 'the client, in the latest payment'))));
Then("he is on Alice Martin's page", () => they(Wait.until(Text.of(Part('main h1', 'the title of the page')), includes('Alice Martin'))));
Then('he reads that no payment was made online yet', () => they(
  Wait.until(Text.of(List()), includes('No payment was made online yet.'))));
Then('she reads whether clients can pay online, and no payment', () => they(
  Ensure.that(Text.of(Part('main [role=status]', 'how the business is paid')), includes('Online payments are on')),
  Ensure.that(List(), not(isPresent())),
));
Then('he is told that they are unavailable, not that there are none', () => they(
  Wait.until(Text.of(Part('[data-payments] [role=alert]', 'the refusal')), equals('The payments are temporarily unavailable.')),
  Ensure.that(Text.of(List()), not(includes('No payment was made'))),
));
