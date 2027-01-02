import { Given, Then, When } from '@cucumber/cucumber';
import { Ensure, equals, includes, isPresent, not } from '@serenity-js/assertions';
import { type Activity, actorCalled, actorInTheSpotlight, Task, Wait } from '@serenity-js/core';
import { By, Click, ModalDialog, Navigate, PageElement, Text } from '@serenity-js/web';
import { accounts, emailsLeave } from './setup.ts';

const they = (...activities: Activity[]) => actorInTheSpotlight().attemptsTo(...activities);
const CLIENTS: Record<string, string> = { Alice: '20000000-0000-0000-0000-00000000000a', Nora: '20000000-0000-0000-0000-000000000001' };
const TheNotice = () => Text.of(PageElement.located(By.css('main p[role=status]')).describedAs('the notice'));
const TheRefusal = () => Text.of(PageElement.located(By.css('main p[role=alert]')).describedAs('the refusal'));
const Member = (name: string) => PageElement.located(By.cssContainingText('[data-team] tbody tr', name)).describedAs(`${name}, in the team`);
const ResetOf = (name: string) => PageElement.located(By.css('button[data-second-factor]')).of(Member(name)).describedAs(`"Reset second factor", for ${name}`);
const ResetOfTheClient = () => PageElement.located(By.css('[data-account] button[data-second-factor]')).describedAs('"Reset second factor"');
const Answer = (yes: boolean) => yes ? ModalDialog.acceptNext() : ModalDialog.dismissNext();
const addressOf = (name: string) => `${name.split(' ')[0].toLowerCase().replace('é', 'e')}@example.ch`;
const factorOf = (name: string) => !!accounts.of(addressOf(name)).factor;
const same = (what: string, found: unknown, expected: unknown) => {
  if (found !== expected) throw new Error(`${what}: ${found}, not ${expected}`);
};

Given(/^(\S+ \S+|Alice) has an app on a phone (?:he|she) lost$/, (name: string) => { accounts.of(addressOf(name)).factor = true; });
Given(/^(\S+ \S+) is locked out, after ten wrong codes$/, (name: string) => { Object.assign(accounts.of(addressOf(name)), { factor: true, locked: true }); });
Given('Nora works for another business, and has an app on a phone she lost', () => accounts.noraWorksElsewhere());
Given('Nora never made an account', async () => same('her accounts', (await accounts.accountsOf('fabien-gerard', CLIENTS.Nora)).length, 0));
Given('no e-mail leaves for now', () => emailsLeave(false));

When(/^Fabien resets (\S+ \S+)'s second factor, (and says yes|then says no)$/, (name: string, how: string) => actorCalled('Fabien').attemptsTo(
  Task.where(`#actor resets the second factor of ${name}`,
    Navigate.to('/team'),
    Wait.until(ResetOf(name), isPresent()),
    Answer(how === 'and says yes'),
    Click.on(ResetOf(name)))));
When(/^Fabien resets the second factor of (Alice|Nora), and says yes$/, (client: string) => actorCalled('Fabien').attemptsTo(
  Task.where(`#actor resets the second factor of ${client}`,
    Navigate.to(`/customers/${CLIENTS[client]}`),
    Wait.until(ResetOfTheClient(), isPresent()),
    Answer(true),
    Click.on(ResetOfTheClient()))));

Then('he was told to make sure that it is really him who asks', () => they(
  Wait.until(TheNotice(), includes('second factor')),
  Ensure.that(ModalDialog.lastDialogMessage(), includes('Make sure that it is really them who asks'))));
Then(/^he reads that (\S+ \S+) was told by e-mail$/, (name: string) => they(
  Wait.until(TheNotice(), equals(`${name} has no second factor any more, and was told by e-mail.`))));
Then('he reads that she was told by e-mail', () => they(
  Wait.until(TheNotice(), equals('Alice Martin has no second factor any more, and was told by e-mail.'))));
Then(/^he is asked to tell (\S+ \S+) himself$/, (name: string) => they(
  Wait.until(TheNotice(), equals(`${name} has no second factor any more, but the e-mail did not leave: please tell them.`))));
Then(/^(\S+ \S+|Alice) has no second factor any more$/, (name: string) => same('their second factor', factorOf(name), false));
Then(/^(\S+ \S+|Nora) still has (?:his|her) second factor$/, (name: string) => same('their second factor', factorOf(name), true));
Then(/^(\S+ \S+) can sign in again$/, async (name: string) => {
  await they(Wait.until(TheNotice(), includes(name)));
  same('locked out', !!accounts.of(addressOf(name)).locked, false);
});
Then('he is told that there is none', () => they(Wait.until(TheRefusal(), equals('There is no second factor to reset.'))));
Then("he is told to ask the platform's operator, and not why", () => they(
  Wait.until(TheRefusal(), equals('This cannot be done here: please ask the platform’s operator.'))));
Then('he cannot reset the second factor of Fabien Gérard', () => they(
  Ensure.that(ResetOf('Marco Rossi'), isPresent()),
  Ensure.that(ResetOf('Fabien Gérard'), not(isPresent()))));
Then('she cannot reset her second factor', () => they(
  Wait.until(Text.of(PageElement.located(By.css('main h1')).describedAs('the title')), includes('Alice')),
  Ensure.that(ResetOfTheClient(), not(isPresent()))));
