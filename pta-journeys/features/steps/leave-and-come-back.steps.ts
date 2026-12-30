import { Given, Then, When } from '@cucumber/cucumber';
import { and, Ensure, equals, includes, isPresent, not } from '@serenity-js/assertions';
import { actorCalled, Wait } from '@serenity-js/core';
import { Click, Enter, Navigate, Text } from '@serenity-js/web';
import { readInTheMail } from '../../src/mailbox.ts';
import { personCalled } from '../../src/people.ts';
import { becomesAClient, Book, BuyTheGroupCard, LAST_BOOTCAMP } from './clients.ts';
import { backOffice, FABIEN, Part, PartSaying, SignIn, site, they, TheTitle, untilThePage } from './pages.ts';
import { reads, Show, unseen } from './show.ts';

const Card = () => PartSaying('li.subscription', '10-session group card');
const TheCard = () => Text.of(Card());
const Booking = () => Part('li.booking:last-of-type', 'the booking, in My space');
const Lost = (what: string) => Part(`[data-lost=${what}]`, `what becomes of the ${what}`);
const CloseIt = () => Part('main button.is-danger', 'the button to close the account');
const OpenItAgain = () => Part('pta-closed-account button.is-primary', 'the button to open the account again');

Given('Clara has the only seat of a class, taken from her 10-session card, and Alice waits for one', async () => {
  await unseen(async () => {
    const field = (name: string) => Part(`form [formcontrolname=${name}]`, `the ${name}`);
    await actorCalled('Dana').attemptsTo(
      SignIn.to(backOffice(FABIEN, `/sessions/${LAST_BOOTCAMP.id}`), personCalled('Dana'), field('maxSeats')),
      Enter.theValue('1').into(field('minSeats')),
      Enter.theValue('1').into(field('maxSeats')),
      Click.on(Part('main form button[type=submit]', 'the button to save')),
      Wait.until(Part('.message[role=status]', 'that it is saved'), isPresent()),
    );
    await becomesAClient('Clara', 'Weber', 'FEMALE');
    await actorCalled('Clara').attemptsTo(BuyTheGroupCard(), Book(LAST_BOOTCAMP, 'the Bootcamp'));
  });
  actorCalled('Clara');
  await untilThePage(site(FABIEN), TheCard(), includes('9 sessions'));
  await unseen(() => actorCalled('Alice').attemptsTo(
    SignIn.to(site(FABIEN, '/login'), personCalled('Alice'), Part('main section.subscriptions', 'My space')),
    Book(LAST_BOOTCAMP, 'the Bootcamp'),
  ));
  await they(Navigate.to(site(FABIEN)), Wait.until(Text.of(Booking()), includes('On the waiting list')), Show.the(Booking(), 'Alice is waiting'));
});

When('Clara asks to close her account', () => actorCalled('Clara').attemptsTo(
  Navigate.to(site(FABIEN, '/me/profile')),
  Click.on(Part('a[href="/me/close"]', 'the link to close the account')),
  Wait.until(CloseIt(), isPresent()),
));
Then('she reads that her session is back on her card, and that her card can no longer be used', () => they(
  Ensure.that(Text.of(Lost('sessions')), and(includes('Bootcamp'), includes('Back on your pass'))),
  Show.the(Lost('sessions'), 'What becomes of her session'),
  Ensure.that(Text.of(Lost('passes')), includes('10-session group card')),
  Show.the(Lost('passes'), 'And of her card'),
));
When('she closes it', () => they(
  Show.the(CloseIt(), 'Nothing is closed until then'),
  Click.on(CloseIt()),
  Wait.until(TheTitle(), equals('Your account here is closed')),
  Show.now('Closed', Part('main', 'the page')),
));
Then('Alice has the seat', async () => {
  actorCalled('Alice');
  await untilThePage(site(FABIEN), Text.of(Booking()), and(includes('Bootcamp'), not(includes('On the waiting list'))));
  await they(Show.the(Booking()));
});
Then('Clara is told by e-mail what was cancelled, and how to come back', async () => {
  await readInTheMail(personCalled('Clara').email, /(Bootcamp)/, 90);
  await reads('Clara', /(account .* closed)/i);
});
When('she comes back to the site, and opens her account again', () => actorCalled('Clara').attemptsTo(
  Navigate.to(site(FABIEN)),
  Wait.until(OpenItAgain(), isPresent()),
  Show.the(OpenItAgain()),
  Click.on(OpenItAgain()),
  Wait.until(Card(), isPresent()),
));
Then('her card has its 10 sessions', async () => {
  await untilThePage(site(FABIEN), TheCard(), includes('10 sessions'));
  await they(Show.the(Card()));
});
