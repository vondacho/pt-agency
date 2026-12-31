import { Given, Then, When } from '@cucumber/cucumber';
import { Ensure, equals, includes, isPresent, not } from '@serenity-js/assertions';
import { actorCalled, actorInTheSpotlight, type Activity, Task, Wait } from '@serenity-js/core';
import { By, Click, Enter, Navigate, PageElement, Select, Text } from '@serenity-js/web';
import { answered } from './setup.ts';
import { Button, Link, NoticeIn, Refusal, ThePage, TheRefusal, TheTitle } from './site.ts';

const they = (...activities: Activity[]) => actorInTheSpotlight().attemptsTo(...activities);
const Field = (name: string) => PageElement.located(By.css(`form [formcontrolname="${name}"]`)).describedAs(`the ${name}`);

/** The identity provider's page (Accounts), where they create an account, or sign in. */
export const SignIn = {
  as: (person: string) => Task.where(`#actor signs in as ${person}`,
    Wait.until(TheIdentityProvider(), equals('Who are you?')),
    Click.on(Link(person))),
};
const TheIdentityProvider = () => Text.of(PageElement.located(By.css('h1')).describedAs('the title'));

const TheirDetails = {
  allButTheBirthDate: () => Task.where('#actor gives a gender and an address',
    Wait.until(Field('gender'), isPresent()),
    Select.value('FEMALE').from(Field('gender')),
    Enter.theValue('Rue du Lac 3').into(Field('streetNo')),
    Enter.theValue('1003').into(Field('zip')),
    Enter.theValue('Lausanne').into(Field('city'))),
  all: () => Task.where('#actor gives a birth date, a gender and an address',
    TheirDetails.allButTheBirthDate(),
    Enter.theValue('1992-03-04').into(Field('birth'))),
  send: () => Task.where('#actor saves the profile', Click.on(PageElement.located(By.css('form button[type=submit]')).describedAs('the button to save'))),
};
const CompleteTheProfile = () => Task.where('#actor goes on to complete the profile',
  Click.on(PageElement.located(By.css('main a[href="/me/complete"]')).describedAs('the link to complete the profile')),
  Wait.until(Field('birth'), isPresent()));

Given(/^(\w+) has just created an account(?:, without confirming (?:his|her) e-mail)?$/, (person: string) => actorCalled(person).attemptsTo(
  Navigate.to('/login'),
  SignIn.as(person),
  CompleteTheProfile(),
));
When(/^(?:she|he) gives (?:her|his) birth date, (?:her|his) gender and (?:her|his) address$/, () => they(TheirDetails.all(), TheirDetails.send()));
When('she gives her gender and her address, not her birth date', () => they(TheirDetails.allButTheBirthDate(), TheirDetails.send()));

When('he completes his profile', () => they(CompleteTheProfile(), TheirDetails.all(), TheirDetails.send()));

Then(/^(?:she|he) arrives in My space$/, () => they(Wait.until(TheTitle(), equals('My space'))));
Then('she is asked for her birth date, and is no client yet', () => they(
  Ensure.that(TheRefusal(), includes('Please give your birth date')),
  Navigate.to('/'),
  Wait.until(TheTitle(), equals('Welcome, Mila')),
));
Then('he is told in French to confirm his e-mail first', () => they(
  Wait.until(Refusal(), isPresent()),
  Ensure.that(TheRefusal(), includes('Confirmez d’abord votre adresse e-mail')),
));
Then('she finds her Unlimited pass in My space', () => they(
  Wait.until(TheTitle(), equals('My space')),
  Wait.until(PageElement.located(By.css('li.subscription')), isPresent()),
  Ensure.that(Text.of(PageElement.located(By.css('li.subscription'))), includes('Unlimited pass')),
));

const opens = (person: string, token: string) => actorCalled(person).attemptsTo(
  Navigate.to(`/invitation#invitation-${token}`),
  Wait.until(TheTitle(), not(equals(''))),
);
Given(/^(\w+) opens the invitation Alice sent (?:her|her friend)$/, (person: string) => opens(person, 'open'));
Given(/^(\w+) opens an invitation whose sessions are no longer in the catalogue$/, (person: string) => opens(person, 'nothing-left'));
When(/^(\w+) opens an invitation that is (used|too old)$/, (person: string, state: string) => opens(person, state === 'used' ? 'used' : 'expired'));

Then('she reads that Alice invites her, and which sessions she can choose from', () => they(
  Ensure.that(TheTitle(), includes('Alice invites you to')),
  Ensure.that(ThePage(), includes('Small group hiit')),
  Ensure.that(ThePage(), includes('Bootcamp')),
));
const CreateTheirAccount = (person: string) => Task.where('#actor creates an account',
  Click.on(PageElement.located(By.css('main a[href^="/login"]')).describedAs('the way to an account')),
  SignIn.as(person),
  CompleteTheProfile());
When('she creates her account', () => they(CreateTheirAccount(actorInTheSpotlight().name)));
When('she creates her account, and registers choosing the Bootcamp', () => they(
  CreateTheirAccount(actorInTheSpotlight().name),
  Wait.until(PageElement.located(By.css('.gift[role=radiogroup]')), isPresent()),
  Click.on(PageElement.located(By.cssContainingText('.gift label', 'Bootcamp')).describedAs('the Bootcamp')),
  TheirDetails.all(),
  TheirDetails.send(),
));

const Invitation = NoticeIn('pta-invitation-notice', 'what became of the invitation');
Then('she reads in My space that her free session is ready', () => they(
  Wait.until(TheTitle(), equals('My space')),
  Wait.until(Text.of(Invitation), includes('Your free session is ready: book it within a month.')),
));
Then('she reads in My space that her account is ready, but not her free session', () => they(
  Wait.until(TheTitle(), equals('My space')),
  Ensure.that(Text.of(Invitation), includes('Your account is ready, but your free session could not be added yet.')),
));
When('invitations can be used again, and she tries again', async () => {
  await answered();
  await they(Click.on(Button('Try again')));
});
Then('she is told to ask the business for her free session', () => they(
  Wait.until(ThePage(), includes('ask us for your free session')),
));
Then(/^(?:she|he) is told "(.+)"$/, (text: string) => they(Wait.until(ThePage(), includes(text))));
Then('she can look at the sessions all the same', () => they(
  Ensure.that(PageElement.located(By.css('main a[href="/sessions"]')).describedAs('the link to the sessions'), isPresent()),
));
Then('he reads that it is for someone new, and that he can forward it', () => they(
  Wait.until(ThePage(), includes('this invitation is for someone new. You can forward it to them.')),
));
