import { Given, Then, When } from '@cucumber/cucumber';
import { ordersUnreadable } from './setup.ts';
import { contain, Ensure, equals, includes, isPresent, not } from '@serenity-js/assertions';
import { type Activity, actorCalled, actorInTheSpotlight, Interaction, Task, Wait } from '@serenity-js/core';
import { By, Click, Navigate, PageElement, PageElements, Text } from '@serenity-js/web';

const CLIENTS: Record<string, string> = { Alice: '20000000-0000-0000-0000-00000000000a', Emma: '20000000-0000-0000-0000-00000000000f' };
const Title = () => PageElement.located(By.css('main h1')).describedAs('the title of the page');
const Button = (name: string) => PageElement.located(By.cssContainingText('[data-account] button', name)).describedAs(`the button "${name}"`);
const TheAccount = () => Text.of(PageElement.located(By.css('[data-account]')).describedAs('what the page says of the account'));
const ThePage = () => Text.of(PageElement.located(By.css('main')).describedAs('the page'));
const TheNotice = () => Text.of(PageElement.located(By.css('.message[role=status]')).describedAs('what the page says'));
const TheClients = () => Text.ofAll(PageElements.located(By.css('table.list tbody tr td:first-child a')).describedAs('the clients listed'));
const they = (...activities: Activity[]) => actorInTheSpotlight().attemptsTo(...activities);

const LookAt = (client: string) => Task.where(`#actor looks at ${client}`,
  Navigate.to(`/customers/${CLIENTS[client]}`),
  Wait.until(Title(), isPresent()));
const LookAtTheClients = () => Task.where('#actor looks at the clients',
  Navigate.to('/customers'),
  Wait.until(TheClients(), contain('Fischer Nora')));

/** What they were told before saying yes: the question is gone by then. */
let said = '';
const StartClosing = () => Task.where('#actor starts closing the account',
  Click.on(Button('Close the account…')),
  Wait.until(Button('Yes, close the account'), isPresent()),
  Interaction.where('#actor reads what it changes', async (actor) => { said = await actor.answer(TheAccount()); }));

Given(/^(Fabien) is looking at (Alice, one of his clients|Emma, whose account he closed)$/, (person: string, client: string) => actorCalled(person).attemptsTo(LookAt(client.split(',')[0])));
When(/^(Dana|Fabien) looks at (Alice|Emma),/, (person: string, client: string) => actorCalled(person).attemptsTo(LookAt(client)));
When('he closes her account', () => they(
  StartClosing(), Click.on(Button('Yes, close the account')), Wait.until(TheNotice(), equals('The account is closed.'))));
When('he starts closing her account, then keeps it open', () => they(StartClosing(), Click.on(Button('Keep it open'))));
When('he opens her account again', () => they(Click.on(Button('Open the account again'))));

Then('he was told that 2 sessions are cancelled, one of them too late to be given back', () => they(
  Ensure.that(said, includes('2 coming sessions are cancelled. 1 is too late to be given back.'))));
Then('Alice is no longer among the clients', () => they(LookAtTheClients(), Ensure.that(TheClients(), not(contain('Martin Alice')))));
Then('Alice is still among the clients', () => they(LookAtTheClients(), Ensure.that(TheClients(), contain('Martin Alice'))));
Then('she is among the closed accounts', () => they(
  Click.on(PageElement.located(By.css('input[name=closed]')).describedAs('"Closed accounts"')),
  Wait.until(TheClients(), contain('Martin Alice'))));
Then('she cannot close her account', () => they(
  Wait.until(Text.of(Title()), includes('Alice')),
  Ensure.that(PageElement.located(By.css('[data-account]')).describedAs('what is done with the account'), not(isPresent()))));
Then('he is told that it is open again', () => they(Wait.until(TheNotice(), equals('The account is open again.'))));
Then('she/he reads {string}, and neither her name nor her e-mail address', (former: string) => they(
  Wait.until(Text.of(Title()), equals(former)),
  ...['Rossi', 'emma@example.ch', 'Martin', 'alice@example.ch'].map((hers) => Ensure.that(ThePage(), not(includes(hers))))));

When(/^(Fabien) looks at the closed accounts$/, (person: string) => actorCalled(person).attemptsTo(
  LookAtTheClients(),
  Click.on(PageElement.located(By.css('input[name=closed]')).describedAs('"Closed accounts"')),
  Wait.until(TheClients(), contain('Rossi Emma'))));
Then('he finds a {string} among them', (former: string) => they(Ensure.that(TheClients(), contain(former))));
When('he looks at the former client', () => they(
  Click.on(PageElement.located(By.cssContainingText('table.list tbody a', 'Former client')).describedAs('the former client')),
  Wait.until(Text.of(Title()), equals('Former client'))));
Then('he reads that who they were is erased, and still the card they had, 7 of its 10 sessions used', () => they(
  Ensure.that(ThePage(), includes('Who this client was is erased for good')),
  Ensure.that(ThePage(), includes('7 / 10'))));
Then('he cannot open the account again', () => they(Ensure.that(Button('Open the account again'), not(isPresent()))));

Given('Fabien is looking at Alice, whose account he has closed', () => actorCalled('Fabien').attemptsTo(
  LookAt('Alice'), StartClosing(), Click.on(Button('Yes, close the account')), Wait.until(Button('Erase who they were…'), isPresent())));
Given('what is to be collected cannot be read', () => ordersUnreadable());
const StartErasing = () => Task.where('#actor starts erasing who the client was',
  Click.on(Button('Erase who they were…')),
  Wait.until(Button('Yes, erase for good'), isPresent()),
  Interaction.where('#actor reads what it changes', async (actor) => { said = await actor.answer(TheAccount()); }));
When('he starts erasing who she was', () => they(StartErasing()));
When('he starts erasing who she was, then does not', () => they(StartErasing(), Click.on(Button('Do not erase'))));
When('he has who she was erased', () => they(
  StartErasing(), Click.on(Button('Yes, erase for good')), Wait.until(TheNotice(), equals('Who they were is erased.'))));
Then('he was told that her steel bottle is still to be collected, and that there is no way back', () => they(
  Ensure.that(said, includes('Paid and not collected yet: Steel bottle.')),
  Ensure.that(said, includes('There is no way back.'))));
Then('he is told to check what is still to be collected first', () => they(Ensure.that(said, includes('check it before you go on'))));
Then('he still reads who she is', () => they(
  Ensure.that(Text.of(Title()), includes('Martin')),
  Ensure.that(Button('Open the account again'), isPresent())));
Then('he may close her account, but not erase who she is', () => they(
  Wait.until(Button('Close the account…'), isPresent()),
  Ensure.that(Button('Erase who they were…'), not(isPresent()))));
Then('she cannot erase who she was', () => they(
  Wait.until(Text.of(Title()), equals('Former client')),
  Ensure.that(Button('Erase who they were…'), not(isPresent()))));
