import { Given, Then, When } from '@cucumber/cucumber';
import { and, Ensure, equals, includes, isPresent, not } from '@serenity-js/assertions';
import { type Actor, actorCalled, actorInTheSpotlight, Task, Wait } from '@serenity-js/core';
import { Attribute, By, Click, Enter, Navigate, PageElements, Text } from '@serenity-js/web';
import { readInTheMail } from '../../src/mailbox.ts';
import { personCalled } from '../../src/people.ts';
import { becomesAClient, Book, BuyTheGroupCard, NEXT_HIIT, PayForATraining } from './clients.ts';
import { backOffice, FABIEN, Part, PartSaying, SignIn, site, they, TheTitle, untilThePage } from './pages.ts';
import { reads, Show, unseen } from './show.ts';

const Booking = () => Part('li.booking', 'the next booking, in My space');
const Card = () => PartSaying('li.subscription', '10-session group card');
const TheCard = () => Text.of(Card());

const CancelTheSession = (id: string, word?: string) => Task.where('#actor cancels the session, and says yes',
  SignIn.to(backOffice(FABIEN, `/sessions/${id}`), personCalled('Dana'), Part('main form button.is-danger', 'the button to cancel it')),
  // loaded: it has a name
  Wait.until(TheTitle(), not(equals('Session'))),
  Click.on(Part('main form button.is-danger', 'the button to cancel it')),
  Wait.until(Part('dialog.ask[open]', 'the question'), isPresent()),
  ...(word ? [Enter.theValue(word).into(Part('dialog.ask[open] textarea[name=word]', 'the word to the clients'))] : []),
  Show.the(Part('dialog.ask[open]', 'the question')),
  Click.on(Part('dialog.ask[open] button.is-danger', 'yes')),
  // back to the planning
  Wait.until(TheTitle(), includes('Sessions')));

let said = '';

// below its minimum, two people, a class takes nothing from a card yet
Given('Lena has booked a class with her 10-session card, and Alice too: it takes place', async () => {
  await unseen(async () => {
    await actorCalled('Alice').attemptsTo(
      SignIn.to(site(FABIEN, '/login'), personCalled('Alice'), Part('main section.subscriptions', 'My space')),
      Book(NEXT_HIIT, 'the Small group HIIT'),
    );
    await becomesAClient('Lena', 'Moser', 'FEMALE');
    await actorCalled('Lena').attemptsTo(BuyTheGroupCard(), Book(NEXT_HIIT, 'the Small group HIIT'));
  });
  await actorCalled('Lena').attemptsTo(
    Navigate.to(site(FABIEN)),
    Wait.until(Booking(), isPresent()),
    Wait.until(TheCard(), includes('9 sessions')),
    Show.the(Card(), 'One session taken from the card'),
  );
});
When('Dana cancels the class, with the word {string}', (word: string) => {
  said = word;
  return actorCalled('Dana').attemptsTo(CancelTheSession(NEXT_HIIT.id, word));
});
Then('Lena has 10 sessions on her card again, and the class has left her space', async () => {
  actorCalled('Lena');
  await untilThePage(site(FABIEN), TheCard(), includes('10 sessions'));
  await they(Ensure.that(Booking(), not(isPresent())), Show.the(Card()));
});
// told within a minute; the business's own first language is French
Then("she is told by e-mail, in English as she reads the site, that her session is back, with Dana's word", async () => {
  const { email } = personCalled('Lena');
  await readInTheMail(email, /has cancelled this session/, 90);
  await readInTheMail(email, /taken from your pass is back on it/);
  await reads('Lena', new RegExp(said));
});

let training = '';
const readTheSession = async (actor: Actor) => (await actor.answer(Attribute.called('data-session').of(Booking())))!;
Given('Jonas has paid online for a personal training with Léa', async () => {
  await unseen(() => becomesAClient('Jonas', 'Frey', 'MALE'));
  await they(PayForATraining(), Navigate.to(site(FABIEN)), Wait.until(Booking(), isPresent()));
  training = await readTheSession(actorInTheSpotlight());
});
When('Dana cancels the training', () => actorCalled('Dana').attemptsTo(CancelTheSession(training)));
Then('Jonas reads that his payment is refunded', async () => {
  actorCalled('Jonas');
  await untilThePage(site(FABIEN), Text.of(Part('ul.paid li', 'what he paid online')), and(includes('Personal training'), includes('Refunded')));
  await they(Ensure.that(Booking(), not(isPresent())), Show.the(Part('ul.paid li', 'what he paid online')));
});
const TheRefund = () => PageElements.located(By.cssContainingText('[data-payments] tbody tr', 'Jonas Frey')).first();
Then('Fabien finds the refund in his payments', () => actorCalled('Fabien').attemptsTo(
  SignIn.to(backOffice(FABIEN, '/payments'), personCalled('Fabien'), Part('[data-payments] tbody tr', 'a payment')),
  Ensure.that(Text.of(TheRefund()), and(includes('Personal training'), includes('Refunded'))),
  Show.the(TheRefund()),
));
