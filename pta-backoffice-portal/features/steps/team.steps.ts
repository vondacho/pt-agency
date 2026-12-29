import { type DataTable, Given, Then, When } from '@cucumber/cucumber';
import { Ensure, equals, includes, isPresent, not } from '@serenity-js/assertions';
import { type Activity, actorCalled, actorInTheSpotlight, Task, Wait } from '@serenity-js/core';
import { By, Click, Enter, ModalDialog, Navigate, PageElement, PageElements, Text, Value } from '@serenity-js/web';
import { accounts, instructors, instructorsCanBeAdded } from './setup.ts';

const they = (...activities: Activity[]) => actorInTheSpotlight().attemptsTo(...activities);
const Part = (css: string, what: string) => PageElement.located(By.css(css)).describedAs(what);
const Field = (name: string) => Part(`[data-add] input[name=${name}]`, `the field "${name}"`);
const ThePage = () => Text.of(Part('main', 'the page')).describedAs('what the page says');
const TheRefusal = () => Text.of(Part('main p[role=alert]', 'the refusal'));
const TheNotice = () => Text.of(Part('main p[role=status]', 'the notice'));
const Row = (name: string) => PageElement.located(By.cssContainingText('[data-team] tbody tr', name)).describedAs(`${name}, in the team`);
const Names = () => PageElements.located(By.css('[data-team] tbody tr td:first-child strong')).describedAs('who is in the team');
const RowButton = (name: string, button: string) => PageElement.located(By.cssContainingText('button', button)).of(Row(name)).describedAs(`"${button}", for ${name}`);
const Tick = (name: string, role: string) => Click.on(PageElement.located(By.css(`input[name=${role}]`)).of(Row(name)).describedAs(`"${role}", for ${name}`));

const OpenTheTeam = () => Task.where('#actor looks at the team', Navigate.to('/team'), Wait.until(Part('[data-team]', 'the team'), isPresent()));
const FillIn = (first: string, last: string, address: string, roles: string[]) => Task.where(`#actor fills in ${first} ${last}, ${address}`,
  Enter.theValue(first).into(Field('firstName')),
  Enter.theValue(last).into(Field('lastName')),
  Enter.theValue(address).into(Field('address')),
  ...roles.map((role) => Click.on(Field(role))));
const Send = () => Click.on(Part('[data-add] button[type=submit]', 'the button to add them'));
const ROLES: Record<string, string[]> = { 'as a coach': ['coach'], 'as staff': ['staff'], 'as a coach and as staff': ['coach', 'staff'], 'as nothing': [] };
const Add = (name: string, address: string, as: string) => {
  const [first, last] = name.split(' ');
  return Task.where(`#actor adds ${name} ${as}`, OpenTheTeam(), FillIn(first, last, address, ROLES[as]), Send());
};
/** What a row says of someone, without the hints: Coach, Staff, Owner, Invited. */
const Badges = (name: string) => Text.ofAll(PageElements.located(By.css('td:nth-child(2) .badge')).of(Row(name))).describedAs(`what ${name} is`);
const Is = (name: string, ...badges: string[]) => Task.where(`#actor sees that ${name} is ${badges.join(', ')}`,
  Wait.until(Badges(name), equals(badges)));

// adding
When(/^Fabien adds (\S+ \S+), (\S+@\S+), (as a coach|as staff|as a coach and as staff)$/, (name: string, address: string, as: string) =>
  actorCalled('Fabien').attemptsTo(Add(name, address, as)));
Given(/^Fabien added (\S+ \S+), (\S+@\S+), (as staff)$/, (name: string, address: string, as: string) =>
  actorCalled('Fabien').attemptsTo(Add(name, address, as), Wait.until(Row(name), isPresent())));
When(/^Fabien fills in "(.*)", "(.*)" and "(.*)", (as a coach|as nothing)$/, (first: string, last: string, address: string, as: string) =>
  actorCalled('Fabien').attemptsTo(OpenTheTeam(), FillIn(first, last, address, ROLES[as]), Send()));
Then('he is told {string}', (refusal: string) => they(Wait.until(TheRefusal(), equals(refusal))));
Then('what he wrote is still there: {string}, {string} and {string}', (first: string, last: string, address: string) => they(
  Ensure.that(Value.of(Field('firstName')), equals(first)),
  Ensure.that(Value.of(Field('lastName')), equals(last)),
  Ensure.that(Value.of(Field('address')), equals(address)),
));
Then(/^he reads that (\S+ \S+) is in the team, and was sent an e-mail$/, (name: string) =>
  they(Wait.until(TheNotice(), equals(`${name} is in the team, and was sent an e-mail.`))));
Then(/^(\S+ \S+) is a coach, and has not accepted yet$/, (name: string) => they(Is(name, 'Coach', 'Invited')));
Then(/^(\S+ \S+) is of the staff, and has not accepted yet$/, (name: string) => they(Is(name, 'Staff', 'Invited')));
Then(/^(\S+ \S+) is a coach and of the staff, and has not accepted yet$/, (name: string) => they(Is(name, 'Coach', 'Staff', 'Invited')));
Then(/^(\S+ \S+) is a coach$/, (name: string) => they(Is(name, 'Coach')));
Then(/^(\S+ \S+) is a coach and of the staff$/, (name: string) => they(Is(name, 'Coach', 'Staff')));

const same = (what: string, found: unknown, expected: unknown) => {
  if (JSON.stringify(found) !== JSON.stringify(expected)) throw new Error(`${what}: ${JSON.stringify(found)}, not ${JSON.stringify(expected)}`);
};
const addressOf = (name: string) => `${name.split(' ')[0].toLowerCase()}@example.ch`;
Then(/^(\S+ \S+) has been invited (to choose her password|twice)$/, (name: string, how: string) =>
  same('invited', accounts.of(addressOf(name)).invited, how === 'twice' ? 2 : 1));
Then(/^(\S+ \S+) is an instructor who can be given sessions$/, async (name: string) =>
  same('the instructor', (await instructors()).filter((i) => i.name === name).map((i) => i.account), [accounts.of(addressOf(name)).id]));
Then(/^(\S+ \S+) is not an instructor$/, async (name: string) => same('the instructors', (await instructors()).filter((i) => i.name === name), []));
Then('Lucia still owns and coaches in her own business, with the same password', () => {
  const lucia = accounts.of('lucia@example.ch');
  same('what she is', [...lucia.roles].sort(), ['fabien-gerard:coach', 'lucia-nunez:coach', 'lucia-nunez:owner']);
  same('invited to choose a password', lucia.invited, 0);
});
Then('the page speaks of Lu Nunez, not of Lucia Núñez nor of her business', () => they(
  Wait.until(Row('Lu Nunez'), isPresent()),
  Ensure.that(ThePage(), not(includes('Núñez'))),
  Ensure.that(ThePage(), not(includes('lucia-nunez'))),
));
Then('he is told that Eve first has to confirm her address', () => they(Wait.until(TheRefusal(), includes('never confirmed'))));
Then(/^(\S+ \S+) is (?:not|no longer) in the team$/, (name: string) => they(Wait.until(Row(name), not(isPresent()))));
Then('he is told that this person is in the team already', () => they(Wait.until(TheRefusal(), includes('in the team already'))));
Then(/^(\S+ \S+) is there once$/, (name: string) => they(
  Ensure.that(Text.ofAll(Names()).as((names) => names.filter((n) => n === name).length), equals(1))));

Given('Tom Frei leads sessions, and cannot sign in', () => actorCalled('Fabien').attemptsTo(
  OpenTheTeam(),
  Ensure.that(Row('Tom Frei'), not(isPresent())),
  Ensure.that(Text.of(Part('[data-without-access]', 'the instructors without access')), includes('Tom Frei')),
));
When('Fabien gives him access with tom@example.ch', () => they(
  Click.on(Part('[data-without-access] button', 'the button to give access')),
  Wait.until(Value.of(Field('firstName')), equals('Tom')),
  Ensure.that(Value.of(Field('lastName')), equals('Frei')),
  Enter.theValue('tom@example.ch').into(Field('address')),
  Send(),
));
Then('Tom Frei is still the same instructor, with his sessions and his ratings', async () => {
  same('Tom', (await instructors()).filter((i) => i.name === 'Tom Frei').map((i) => i.id), ['60000000-0000-0000-0000-000000000009']);
  await they(Ensure.that(Part('[data-without-access]', 'the instructors without access'), not(isPresent())));
});

Given('instructors cannot be added for now', () => instructorsCanBeAdded(false));
Then('he is told that it was not finished', () => they(Wait.until(TheRefusal(), includes('was not finished'))));
When('instructors can be added again, and he tries again', async () => {
  await instructorsCanBeAdded(true);
  await they(Send());
});

// who works here
Then('he sees the team:', (table: DataTable) => they(
  Ensure.that(Text.ofAll(Names()), equals(table.hashes().map((row) => row.who))),
  ...table.hashes().map(({ who, what }) => Is(who, ...what.split(', '))),
));
When(/^(?:Fabien|he) sends (\S+ \S+) the invitation again$/, (name: string) => they(Click.on(RowButton(name, 'Send the invitation again'))));
Then('he reads that it was sent again', () => they(Wait.until(TheNotice(), includes('was sent to Sam Weber again'))));
When(/^(?:Fabien|he) makes (\S+ \S+) (of the staff|a coach) too$/, (name: string, what: string) => actorCalled('Fabien').attemptsTo(
  OpenTheTeam(),
  Click.on(RowButton(name, 'Change roles')),
  Tick(name, what === 'a coach' ? 'coach' : 'staff'),
  Click.on(RowButton(name, 'Save')),
));

const Remove = (name: string, yes: boolean) => Task.where(`#actor removes ${name}, and says ${yes ? 'yes' : 'no'}`,
  OpenTheTeam(),
  yes ? ModalDialog.acceptNext() : ModalDialog.dismissNext(),
  Click.on(RowButton(name, 'Remove')));
When(/^Fabien removes (\S+ \S+), (and says yes|then says no)$/, (name: string, how: string) => actorCalled('Fabien').attemptsTo(Remove(name, how === 'and says yes')));
Given(/^Fabien removed (\S+ \S+)$/, (name: string) => actorCalled('Fabien').attemptsTo(Remove(name, true), Wait.until(Row(name), not(isPresent()))));
Then('he was told that 2 coming sessions will need another instructor, and that her work elsewhere stays', () => they(
  Wait.until(TheNotice(), includes('no longer works here')),
  Ensure.that(ModalDialog.lastDialogMessage(), includes('2 coming sessions will need another instructor.')),
  Ensure.that(ModalDialog.lastDialogMessage(), includes('their work elsewhere stay')),
));
When('Dana opens the back office', () => actorCalled('Dana').attemptsTo(Navigate.to('/')));
Then('she is told that she has no access', () => they(Wait.until(Part('.no-access', 'that she has no access'), isPresent())));

When('Fabien looks at the team', () => actorCalled('Fabien').attemptsTo(OpenTheTeam()));
Then('he cannot remove Fabien Gérard, nor make anyone an owner', () => they(
  Ensure.that(Row('Fabien Gérard'), isPresent()),
  Ensure.that(RowButton('Fabien Gérard', 'Remove'), not(isPresent())),
  Click.on(RowButton('Marco Rossi', 'Change roles')),
  Ensure.that(Text.of(Row('Marco Rossi')), not(includes('Owner'))),
  Ensure.that(ThePage(), includes('Owners are added and removed by the platform’s operator.')),
));
When('Dana looks at the instructors', () => actorCalled('Dana').attemptsTo(Navigate.to('/coaches'), Wait.until(Part('.coach select', 'a rating'), isPresent())));
Then('she can rate them, and nothing leads to the team', () => they(Ensure.that(Part('a[href="/team"]', 'the way to the team'), not(isPresent()))));
Then("the team's page is not hers to see", () => they(
  Navigate.to('/team'),
  Wait.until(TheRefusal(), equals('You are not allowed to do this.')),
  Ensure.that(Part('[data-team]', 'the team'), not(isPresent())),
));
Given('the accounts do not answer', () => accounts.answers(false));
When('Fabien opens the team', () => actorCalled('Fabien').attemptsTo(Navigate.to('/team')));
Then('he is told that the team is temporarily unavailable', () => they(Wait.until(TheRefusal(), includes('temporarily unavailable'))));
When('the accounts answer again, and he tries again', async () => {
  accounts.answers(true);
  await they(Click.on(Part('main p[role=alert] button', 'the button to try again')));
});
