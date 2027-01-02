import { Given, Then, When } from '@cucumber/cucumber';
import { Ensure, equals, includes, isPresent, matches, not } from '@serenity-js/assertions';
import { actorCalled, Task, Wait } from '@serenity-js/core';
import { By, Clear, Click, Enter, Navigate, PageElements, Select, Text } from '@serenity-js/web';
import { newcomer, personCalled } from '../../src/people.ts';
import { ChooseAPassword, FABIEN, backOffice, console as platformConsole, inDays, Part, PartSaying, SignIn, site, TheTitle, they, workspace } from './pages.ts';
import { AnAppOnMyPhone, SecondFactor } from './second-factor.ts';
import { reads, Show } from './show.ts';

/** Another one at each run: a business is there for good. */
const NORD = `studio-nord-${Date.now().toString(36)}`;
const CLASS = 'Nordic strength';
const DAY = inDays(7);

const Business = (css: string, what: string) => Part(`[data-business] ${css}`, what);
const AddAnAddress = (which: number, portal: string) => Task.where(`#actor gives an address to ${portal}`,
  Click.on(Business('p button', 'the button to add an address')),
  Enter.theValue(`${NORD}.localhost`).into(Business(`:nth-child(${which} of .host-row) input[name=host]`, 'the address')),
  Select.value(portal).from(Business(`:nth-child(${which} of .host-row) select`, 'the portal')));

Given('Olga has registered Studio Nord, and made Sofia its owner', () => {
  const sofia = newcomer('Sofia', 'Brandt', 'owner');
  const Owner = (name: string) => Part(`[data-add-owner] input[name=${name}]`, `the ${name}`);
  return actorCalled('Olga').attemptsTo(
    SignIn.to(`${platformConsole}/businesses/new`, personCalled('Olga'), Business('input[name=slug]', 'the slug')),
    Enter.theValue(NORD).into(Business('input[name=slug]', 'the slug')),
    Enter.theValue('Studio Nord').into(Business('input[name=name]', 'the name')),
    AddAnAddress(1, 'WWW'),
    AddAnAddress(2, 'BACKOFFICE'),
    AddAnAddress(3, 'WORKSPACE'),
    Show.now('A new business', Part('main', 'the page')),
    Click.on(Business('button[type=submit]', 'the button to save')),
    Wait.until(Text.of(Part('main [role=status]', 'the notice')), includes('Studio Nord is saved.')),
    Enter.theValue(sofia.firstName).into(Owner('firstName')),
    Enter.theValue(sofia.lastName).into(Owner('lastName')),
    Enter.theValue(sofia.email).into(Owner('email')),
    Click.on(Part('[data-add-owner] button[type=submit]', 'the button to add an owner')),
    Wait.until(Text.of(Part('main [role=status]', 'the notice')), includes(`${sofia.email} is an owner now`)),
    Show.the(Part('main [role=status]', 'the notice'), 'Its owner'),
  );
});

When("Sofia chooses her password from the e-mail she got, adds her phone's app, and opens her back office from there", async () => {
  const sofia = personCalled('Sofia');
  const link = await reads('Sofia', /(http:\/\/localhost:8180\/ui\/v2\/login\/verify\?[^\s"'<>]+)/);
  await actorCalled('Sofia').attemptsTo(Navigate.to(link), ChooseAPassword.as(sofia),
    Show.now('Her password is chosen'),
    Click.on(Part('a[data-invited-to=BACKOFFICE]', 'the way to her back office')),
    SignIn.again(sofia),
    Wait.until(AnAppOnMyPhone(), isPresent()),
    Show.now('A second factor, besides her password'),
    SecondFactor.givenBy(sofia),
    Wait.until(Text.of(Part('header', 'the header')), includes('Sofia Brandt')),
    Show.now('Her back office'));
});

const Field = (name: string) => Part(`main form [formcontrolname="${name}"]`, `the ${name}`);
const Write = (value: string, name: string) => Task.where(`#actor writes "${value}"`, Clear.theValueOf(Field(name)), Enter.theValue(value).into(Field(name)));
const Save = () => Click.on(Part('main form button[type=submit]', 'the button to save'));

const AddMarco = () => {
  const marco = personCalled('Marco');
  const New = (name: string) => Part(`[data-add] input[name=${name}]`, `the ${name}`);
  return Task.where('#actor adds Marco to the team, as a coach',
    Navigate.to(backOffice(NORD, '/team')),
    Wait.until(New('address'), isPresent()),
    Enter.theValue(marco.firstName).into(New('firstName')),
    Enter.theValue(marco.lastName).into(New('lastName')),
    Enter.theValue(marco.email).into(New('address')),
    Click.on(New('coach')),
    Click.on(Part('[data-add] button[type=submit]', 'the button to add them')),
    Wait.until(PartSaying('[data-team] tbody tr', 'Marco Rossi'), isPresent()),
    Show.the(PartSaying('[data-team] tbody tr', 'Marco Rossi'), 'A coach'));
};
const AddAVenue = () => Task.where('#actor adds a venue',
  Navigate.to(backOffice(NORD, '/venues')),
  Click.on(PartSaying('main button', 'New venue')),
  Enter.theValue('Halle Nord').into(Field('name')),
  Enter.theValue('Route du Nord 1, 1018 Lausanne').into(Field('address')),
  Save(),
  Wait.until(PartSaying(':is(main table tr, main article)', 'Halle Nord'), isPresent()),
  Show.the(PartSaying(':is(main table tr, main article)', 'Halle Nord'), 'A venue'));
const AddAClass = () => Task.where('#actor adds a class',
  Navigate.to(backOffice(NORD, '/articles/new')),
  Click.on(Part('input[name=type][value=GROUP]', 'a group class')),
  Enter.theValue(CLASS).into(Field('name')),
  Enter.theValue('Strength for everyone, in small groups.').into(Field('description')),
  Write('25', 'price'),
  Save(),
  Wait.until(TheTitle(), equals(CLASS)),
  Show.now('A class'));
const PlanTheClass = () => Task.where('#actor plans the class for next week, with Marco',
  Navigate.to(backOffice(NORD, '/sessions/new')),
  Wait.until(PartSaying('[formcontrolname=articleId] option', CLASS), isPresent()),
  Select.option(CLASS).from(Field('articleId')),
  Write(DAY, 'day'),
  Write('18:00', 'start'),
  Write('19:00', 'stop'),
  Select.option('Halle Nord').from(Field('venueId')),
  Select.option('Marco Rossi').from(Field('instructorId')),
  Show.now('Planned, with Marco'),
  Save(),
  Wait.until(TheTitle(), equals(CLASS)));

When('she adds Marco to her team, a venue and a class, and plans it for next week with him', () =>
  they(AddMarco(), AddAVenue(), AddAClass(), PlanTheClass()));

const SessionsThatDay = () => Text.ofAll(PageElements.located(By.css('pta-day-view article .title-button'))).describedAs('the sessions of that day');
const theSiteThatDay = (business: string) => site(business, `/sessions?view=day&date=${DAY}`);
Then("a visitor finds the class on Studio Nord's site", () => actorCalled('A visitor').attemptsTo(
  Navigate.to(theSiteThatDay(NORD)),
  Wait.until(SessionsThatDay(), equals([CLASS])),
  Show.the(Part('pta-day-view article', 'the class')),
));

Then("it is not on Fabien Gérard's", () => they(
  Navigate.to(theSiteThatDay(FABIEN)),
  Wait.until(Part('pta-day-view:not(.is-refreshing)', 'the day, loaded'), isPresent()),
  Ensure.that(Text.of(Part('main', 'the page')), not(includes(CLASS))),
  Show.now(undefined, Part('main', 'the page')),
));

const TheClass = () => Text.of(Part('main table.sessions', 'his sessions of that day'));
Then("Marco finds it in his agenda at Studio Nord, and at Fabien Gérard's, where it is named as Studio Nord's", () => actorCalled('Marco').attemptsTo(
  SignIn.to(workspace(NORD, `/agenda?view=day&date=${DAY}`), personCalled('Marco'), Part('main h1', 'his agenda')),
  Wait.until(TheClass(), includes(CLASS)),
  Show.the(Part('main table.sessions', 'his sessions of that day'), 'At Studio Nord'),
  // one agenda for all the businesses a coach works for
  Navigate.to(workspace(FABIEN, `/agenda?view=day&date=${DAY}`)),
  Wait.until(TheClass(), matches(new RegExp(`${CLASS}\\s+Studio Nord`))),
  Show.the(PartSaying('main table.sessions tr', CLASS), 'At Fabien Gérard’s'),
));
