import { Given, Then, When } from '@cucumber/cucumber';
import { Ensure, equals, includes, isPresent, not } from '@serenity-js/assertions';
import { actorCalled, Task, Wait } from '@serenity-js/core';
import { By, Click, Enter, Navigate, PageElement, Select, Text, Value } from '@serenity-js/web';
import { meanwhile, opensTheWorkspaceOf, speaks } from './setup.ts';
import { Part, TheNotice, ThePage, TheRefusal, they, TheTitle } from './workspace.ts';

const MARCO = 'c0000000-0000-0000-0000-000000000002';
const Field = (name: string) => Part(`main form [name=${name}]`, `the field "${name}"`);
const Send = () => Click.on(Part('main form button[type=submit]', 'the button to send it'));
const Row = (of: 'invitation' | 'gift', whom: string) => PageElement.located(By.cssContainingText(`tr[data-${of}]`, whom)).describedAs(`the ${of} of ${whom}`);
const RowButton = (of: 'invitation' | 'gift', whom: string, name: string) =>
  PageElement.located(By.cssContainingText('button', name)).of(Row(of, whom)).describedAs(`"${name}", for ${whom}`);

// invitations
const LookAtTheInvitations = (title = 'Invitations') => Task.where('#actor looks at their invitations', Navigate.to('/invitations'), Wait.until(TheTitle(), equals(title)));
const Invite = (address: string, language?: string) => Task.where(`#actor invites ${address}`,
  Wait.until(Field('address'), isPresent()),
  Enter.theValue(address).into(Field('address')),
  ...(language ? [Select.option(language).from(Field('language'))] : []),
  Send());

When(/^(\S+) looks at (?:his|her) invitations$/, (person: string) => actorCalled(person).attemptsTo(LookAtTheInvitations()));
Given(/^(\w+) is looking at his invitations, and may invite (\d) more people this year$/, (person: string, left: string) => actorCalled(person).attemptsTo(
  LookAtTheInvitations(),
  Wait.until(ThePage(), includes(`You can invite ${left} more people this year.`)),
));
When('he invites pia@example.ch, in German', () => they(Invite('pia@example.ch', 'Deutsch')));
Then('he reads that the invitation is sent', () => they(Wait.until(TheNotice(), equals('Invitation sent to pia@example.ch.'))));
Then(/^it waits for an answer, and he may invite (\d) more people this year$/, (left: string) => they(
  Wait.until(Row('invitation', 'pia@example.ch'), isPresent()),
  Ensure.that(Text.of(Row('invitation', 'pia@example.ch')), includes('Waiting')),
  Ensure.that(ThePage(), includes(`You can invite ${left} more people this year.`)),
));
Then('the invitation is in German', async () => {
  const sent = await meanwhile('Customer API', 'GET', `/invitations?inviter=${MARCO}`);
  const pias = sent.find((i: { address?: string }) => i.address === 'pia@example.ch');
  if (pias?.language !== 'de') throw new Error(`Pia's invitation is in "${pias?.language}"`);
});

Given(/^Marco reads in (English|French)$/, async (language: string) => {
  if (language === 'French') speaks('Marco', 'fr');
  await actorCalled('Marco').attemptsTo(Navigate.to('/invitations'), Wait.until(Field('address'), isPresent()));
});
When('he invites julien@example.ch', () => they(Invite('julien@example.ch')));
Then('he is told {string}', (said: string) => they(Wait.until(TheRefusal(), equals(said))));

Then('she is told that she has none left this year', () => they(Wait.until(ThePage(), includes('You have no invitation left this year.'))));
When("she sends Nina's invitation again", () => they(Click.on(RowButton('invitation', 'nina@example.ch', 'Send again'))));
Then('she reads that a new link left for nina@example.ch', () => they(Wait.until(TheNotice(), equals('Invitation sent to nina@example.ch.'))));

Given('Marco invited pia@example.ch', () => actorCalled('Marco').attemptsTo(
  LookAtTheInvitations(), Invite('pia@example.ch'),
  Wait.until(TheNotice(), equals('Invitation sent to pia@example.ch.')),
  Wait.until(RowButton('invitation', 'pia@example.ch', 'Cancel'), isPresent()),
));
When('he cancels the invitation', () => they(Click.on(RowButton('invitation', 'pia@example.ch', 'Cancel'))));
Then('he reads that its link no longer works', () => they(
  Wait.until(TheNotice(), equals('Invitation to pia@example.ch cancelled: its link no longer works.')),
  Wait.until(Text.of(Row('invitation', 'pia@example.ch')), includes('Cancelled')),
));
Then('he sees that Julien Favre registered', () => they(
  Wait.until(Row('invitation', 'Julien Favre'), isPresent()),
  Ensure.that(Text.of(Row('invitation', 'Julien Favre')), includes('Registered')),
));
When("Léa looks at her invitations to Lucia's", async () => {
  opensTheWorkspaceOf('Léa', 'lucia-nunez');
  await actorCalled('Léa').attemptsTo(LookAtTheInvitations());
});
Then('she is told that the owner first chooses the sessions to offer', () => they(
  Wait.until(ThePage(), includes('the owner first chooses the sessions to offer')),
  Ensure.that(Field('address'), not(isPresent())),
));
Then('he is told that the invitations are temporarily unavailable', () => they(Wait.until(TheRefusal(), includes('The invitations are temporarily unavailable.'))));

// gifts
const LookAtTheGifts = () => Task.where('#actor looks at their gifts', Navigate.to('/gifts'), Wait.until(TheTitle(), equals('Gifts')));
const CARD = '10-session group card';
const CARD_ID = '50000000-0000-0000-0000-000000000004';
const Offer = (address: string, message?: string) => Task.where(`#actor offers a card to ${address}`,
  LookAtTheGifts(),
  Wait.until(Field('article'), isPresent()),
  Select.value(CARD_ID).from(Field('article')),
  Enter.theValue(address).into(Field('address')),
  ...(message ? [Enter.theValue(message).into(Field('message'))] : []));
const OnThePaymentPage = (link: string) => PageElement.located(By.cssContainingText('a', link)).describedAs(`"${link}" on the payment page`);

When(/^(\w+) looks at his gifts$/, (person: string) => actorCalled(person).attemptsTo(LookAtTheGifts()));
When('Marco offers the 10-session group card, for CHF {int}, to elena@example.ch', (price: number) => actorCalled('Marco').attemptsTo(
  Offer('elena@example.ch'),
  Ensure.that(Text.of(Part('main form button[type=submit]', 'the button to pay')), includes(`${price}.00`)),
  Send(),
  Wait.until(OnThePaymentPage('Pay'), isPresent()),
));
When('he pays it', () => they(Click.on(OnThePaymentPage('Pay'))));
When('he comes back without paying it', () => they(Click.on(OnThePaymentPage('Back'))));
const Payment = () => Text.of(Part('main [data-payment]', 'how the payment goes'));
Then('he reads that it is paid, and his gift is sent', () => they(Wait.until(Payment(), equals('Thank you, it’s paid: your gift is sent.'))));
Then('he reads that nothing was charged, and his gift waits to be paid', () => they(
  Wait.until(Payment(), includes('Nothing was charged.')),
  Wait.until(Row('gift', 'Not paid'), isPresent()),
));
When('he cancels it', () => they(Click.on(RowButton('gift', 'Not paid', 'Cancel'))));
Then('he reads that the gift to elena@example.ch is cancelled', () => they(
  Wait.until(TheNotice(), equals('Gift to elena@example.ch cancelled.')),
  Wait.until(Row('gift', 'Cancelled'), isPresent()),
));
When('Marco offers a card with the message {string}', (message: string) => actorCalled('Marco').attemptsTo(Offer('elena@example.ch', message), Send()));
Then('he is told that a message has no link, and what he wrote is still there', () => they(
  Wait.until(TheRefusal(), includes('link')),
  Ensure.that(Value.of(Field('message')), equals('Look at www.example.com')),
  Ensure.that(Value.of(Field('address')), equals('elena@example.ch')),
));
When('Marco sends his gift again, to elena.rossi@example.ch', () => actorCalled('Marco').attemptsTo(
  LookAtTheGifts(),
  Click.on(RowButton('gift', 'Waiting', 'Send again')),
  Enter.theValue('elena.rossi@example.ch').into(Field('newAddress')),
  Click.on(Part('[data-again] button[type=submit]', 'the button to send a new link')),
));
Then('he reads that a new link left for elena.rossi@example.ch', () => they(
  Wait.until(TheNotice(), equals('New link sent to elena.rossi@example.ch: the former no longer works.')),
));
When("Léa looks at the gifts at Lucia's", async () => {
  opensTheWorkspaceOf('Léa', 'lucia-nunez');
  await actorCalled('Léa').attemptsTo(LookAtTheGifts());
});
Then('she is told that only the owner can offer there', () => they(
  Wait.until(ThePage(), includes('This business takes no online payment yet: only the owner can offer')),
  Ensure.that(Field('article'), not(isPresent())),
));
Then('he is told that payment is temporarily unavailable, not that there is none', () => they(
  Wait.until(ThePage(), includes('temporarily unavailable')),
  Ensure.that(ThePage(), not(includes('takes no online payment'))),
  Ensure.that(Field('article'), not(isPresent())),
));
Then('he still sees the gift he offered, and is told that nothing can be offered for now', () => they(
  Wait.until(Row('gift', CARD), isPresent()),
  Ensure.that(ThePage(), includes('temporarily unavailable')),
  Ensure.that(Field('article'), not(isPresent())),
));
Then('he can offer a card', () => they(Wait.until(Field('article'), isPresent()), Ensure.that(Text.of(Field('article')), includes(CARD))));
