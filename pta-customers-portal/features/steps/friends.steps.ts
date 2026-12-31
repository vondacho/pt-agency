import { Given, Then, When } from '@cucumber/cucumber';
import { Ensure, equals, includes, isPresent, not } from '@serenity-js/assertions';
import { actorCalled, actorInTheSpotlight, type Activity, Task, Wait } from '@serenity-js/core';
import { By, Click, Enter, Navigate, PageElement, Select, Text, Value } from '@serenity-js/web';
import { OnThePaymentPage } from './planning.ts';
import { answered } from './setup.ts';
import { InItem, LookAt } from './shop.ts';
import { SignIn } from './signing-up.steps.ts';
import { Button, NoticeIn, ThePage, TheRefusal, TheTitle } from './site.ts';

const they = (...activities: Activity[]) => actorInTheSpotlight().attemptsTo(...activities);
const part = (panel: string, css: string, what: string) => PageElement.located(By.css(`${panel} ${css}`)).describedAs(what);

// inviting
const Invite = 'pta-invite-panel';
const Invitation = () => part(Invite, 'li', 'the invitation');
let invited = '';
When(/^(Alice) invites (\S+)$/, (person: string, address: string) => {
  invited = address;
  return actorCalled(person).attemptsTo(
    LookAt.mySpace(),
    Wait.until(part(Invite, 'input[type=email]', 'the address'), isPresent()),
    Enter.theValue(address).into(part(Invite, 'input[type=email]', 'the address')),
    Click.on(part(Invite, 'button[type=submit]', 'the button to send')),
  );
});
Then('she reads that the invitation is sent', () => they(
  Wait.until(Text.of(part(Invite, '[role=status]', 'the answer')), includes(`Invitation sent to ${invited}.`)),
));
Then('she sees it waiting', () => they(
  Wait.until(Text.of(Invitation()), includes('Waiting · until')),
  Ensure.that(Text.of(Invitation()), includes(invited)),
));
When('she cancels it', () => they(Click.on(part(Invite, 'li button', 'the button to cancel it'))));
Then('she sees it cancelled', () => they(
  Wait.until(Text.of(Invitation()), includes('Cancelled · sent on')),
  Ensure.that(part(Invite, 'li button', 'a button to cancel it'), not(isPresent())),
));
Then("she reads only that this address can't be invited", () => they(
  Wait.until(Text.of(part(Invite, '[role=alert]', 'the refusal')), equals('This address can’t be invited.')),
));
Then('he reads that he has no invitation left, and cannot send any', () => they(
  Wait.until(Text.of(PageElement.located(By.css(Invite))), includes('You have no invitation left for now.')),
  Ensure.that(part(Invite, 'form', 'a form'), not(isPresent())),
));

// offering
const Offer = 'pta-offer-form';
When(/^(Alice) offers the (.+) to (\S+), with the message "(.+)"$/, (person: string, name: string, address: string, message: string) =>
  actorCalled(person).attemptsTo(
    LookAt.theShop(),
    Click.on(InItem(name, 'Offer it')),
    Enter.theValue(address).into(part(Offer, 'input[type=email]', 'the address')),
    Enter.theValue(message).into(part(Offer, 'textarea', 'the message')),
    Click.on(part(Offer, 'button[type=submit]', 'the button to pay')),
  ));
When('she pays', () => they(OnThePaymentPage.pay()));
When('she comes back without paying', () => they(OnThePaymentPage.goBack()));
Then('she reads that her gift is on its way', () => they(
  Wait.until(ThePage(), includes('Your gift, 10-session group card, is on its way by e-mail. You paid CHF 220.00')),
));
const Gifts = 'pta-my-gifts';
const Gift = () => part(Gifts, 'li', 'the gift');
const TheAnswer = () => Text.of(part(Gifts, '[role=status]', 'the answer'));
Then('her gift waits in My space, to be paid', () => they(
  Wait.until(TheAnswer(), includes('Nothing was charged. Your gift waits here')),
  Ensure.that(Text.of(Gift()), includes('Not paid')),
  Ensure.that(part(Gifts, 'li .action', 'the button to pay'), isPresent()),
));
When('she cancels her gift', () => they(Click.on(part(Gifts, 'li .link', 'the button to cancel it'))));
Then('she reads that it is cancelled', () => they(
  Wait.until(TheAnswer(), includes('Gift to elena@example.ch cancelled.')),
  Wait.until(Text.of(Gift()), includes('Cancelled')),
));
Then('she is told that a message has no link, and hers is kept', () => they(
  Wait.until(Text.of(part(Offer, '[role=alert]', 'the refusal')), includes('no links')),
  Ensure.that(Value.of(part(Offer, 'textarea', 'the message')), equals('Look at www.example.com')),
));
When(/^(Julien) sends his gift again, to (\S+)$/, (person: string, address: string) => actorCalled(person).attemptsTo(
  LookAt.mySpace(),
  Wait.until(Gift(), isPresent()),
  Click.on(Button('Send again')),
  Enter.theValue(address).into(part(Gifts, 'input[type=email]', 'the address')),
  Click.on(Button('Send a new link')),
));
Then('he reads that a new link left, and that the former no longer works', () => they(
  Wait.until(TheAnswer(), equals('New link sent to elena.rossi@example.ch: the former no longer works.')),
));

// receiving
let links = 0;
/** A link not used yet: each works once. */
const newLink = () => `0e000000-0000-0000-0000-0000000001${String(links++).padStart(2, '0')}`;
const open = (person: string, token: string) => actorCalled(person).attemptsTo(
  Navigate.to(`/gift#${token}`),
  Wait.until(TheTitle(), not(equals(''))),
);
When(/^(\w+) opens the link of a gift from Alice$/, (person: string) => open(person, newLink()));
When(/^(\w+) opens the link of a gift that was accepted already$/, (person: string) => open(person, '0e000000-0000-0000-0000-000000000004'));
Then('he reads that Alice offers him the 10-session group card, and her message', () => they(
  Ensure.that(TheTitle(), equals('Alice has a gift for you')),
  Ensure.that(ThePage(), includes('10-session group card')),
  Ensure.that(ThePage(), includes('Happy birthday!')),
));
const Accept = () => Task.where('#actor accepts the gift', Click.on(Button('Add it to my space')));
When('he accepts it', () => they(Accept()));
const TheGift = NoticeIn('pta-gift-notice', 'what is told of the gift');
Then(/^(?:she|he) reads in My space that (?:her|his) gift is there$/, () => they(
  Wait.until(TheTitle(), equals('My space')),
  Wait.until(Text.of(TheGift), includes('Your gift is in your space.')),
));
When('he signs in', () => they(
  Click.on(PageElement.located(By.css('main a[href^="/login"]')).describedAs('the way to sign in')),
  SignIn.as(actorInTheSpotlight().name),
  Wait.until(TheTitle(), equals('My space')),
));
Then('My space tells him that a gift is waiting', () => they(
  Wait.until(TheGift, isPresent()),
  Ensure.that(Text.of(TheGift), includes('A gift is waiting for you.')),
));
When('he goes to it, and accepts it', () => they(
  Click.on(PageElement.located(By.css('pta-gift-notice a[href="/gift"]')).describedAs('the link to the gift')),
  Wait.until(TheTitle(), equals('Alice has a gift for you')),
  Accept(),
));
When('he closes the message about his gift', () => they(
  Wait.until(TheGift, isPresent()),
  Click.on(PageElement.located(By.cssContainingText('pta-gift-notice button', 'Not now')).describedAs('the button to close it')),
));
Then('My space no longer speaks of it', () => they(
  Wait.until(TheGift, not(isPresent())),
  LookAt.mySpace(),
  Ensure.that(TheGift, not(isPresent())),
));

// rewards
const Rewards = 'pta-my-rewards';
const SESSIONS: Record<string, string> = {
  HIIT: '10000000-0000-0000-0000-000000000002', Bootcamp: '10000000-0000-0000-0000-000000000003',
};
const ComeToChoose = () => Task.where('#actor comes from the e-mail to choose a reward',
  Navigate.to('/?reward=choose'),
  Wait.until(TheTitle(), equals('My space')));
const Choice = () => part(Rewards, 'select', 'the choice of a session');
Given(/^(\w+) comes to choose (?:her|his) reward$/, (person: string) => actorCalled(person).attemptsTo(ComeToChoose()));
When(/^(\w+) comes to choose (?:her|his) reward, and takes the (.+)$/, (person: string, session: string) => actorCalled(person).attemptsTo(
  ComeToChoose(),
  Wait.until(Choice(), isPresent()),
  Select.value(SESSIONS[session]).from(Choice()),
  Click.on(Button('Take it')),
));
Then('she reads that the HIIT is hers, to book within a month', () => they(
  Wait.until(Text.of(part(Rewards, '[role=status]', 'the answer')), equals('Small group hiit is yours: book it within a month.')),
  Wait.until(Text.of(part(Rewards, 'li', 'the reward')), includes('From ')),
));
Then('he is told that he still holds a free pass for it, and to choose another one', () => they(
  Wait.until(Text.of(part(Rewards, '[role=alert]', 'the refusal')), includes('You still hold a free pass for this session: choose another one')),
  Ensure.that(Choice(), isPresent()),
));
Then('he is told that his rewards cannot be read', () => they(
  Wait.until(part(Rewards, '[role=alert]', 'the refusal'), isPresent()),
  Ensure.that(TheRefusal(), includes('Your rewards cannot be read for now.')),
));
When('they can be read again, and he tries again', async () => {
  await answered();
  await they(Click.on(Button('Try again')));
});
Then('he can choose his free session', () => they(Wait.until(Choice(), isPresent())));
