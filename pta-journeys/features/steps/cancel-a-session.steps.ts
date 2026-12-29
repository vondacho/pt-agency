import { Given, Then, When } from '@cucumber/cucumber';
import { and, Ensure, includes, isPresent, not } from '@serenity-js/assertions';
import { type Actor, actorCalled, actorInTheSpotlight, Task, Wait } from '@serenity-js/core';
import { Attribute, By, Click, ModalDialog, Navigate, PageElements, Text } from '@serenity-js/web';
import { personCalled } from '../../src/people.ts';
import { becomesAClient, Book, BuyTheGroupCard, NEXT_HIIT, PayForATraining } from './clients.ts';
import { backOffice, FABIEN, Part, PartSaying, SignIn, site, they, TheTitle, untilThePage } from './pages.ts';

const Booking = () => Part('li.booking', 'the next booking, in My space');
const TheCard = () => Text.of(PartSaying('li.subscription', '10-session group card'));

const CancelTheSession = (id: string) => Task.where('#actor cancels the session, and says yes',
  SignIn.to(backOffice(FABIEN, `/sessions/${id}`), personCalled('Dana'), Part('main form button.is-danger', 'the button to cancel it')),
  ModalDialog.acceptNext(),
  Click.on(Part('main form button.is-danger', 'the button to cancel it')),
  // back to the planning
  Wait.until(TheTitle(), includes('Sessions')));

// below its minimum, two people, a class takes nothing from a card yet
Given('Lena has booked a class with her 10-session card, and Alice too: it takes place', async () => {
  await actorCalled('Alice').attemptsTo(
    SignIn.to(site(FABIEN, '/login'), personCalled('Alice'), Part('main section.subscriptions', 'My space')),
    Book(NEXT_HIIT, 'the Small group HIIT'),
  );
  await becomesAClient('Lena', 'Moser', 'FEMALE');
  await actorCalled('Lena').attemptsTo(
    BuyTheGroupCard(),
    Book(NEXT_HIIT, 'the Small group HIIT'),
    Navigate.to(site(FABIEN)),
    Wait.until(Booking(), isPresent()),
    Wait.until(TheCard(), includes('9 sessions')),
  );
});
When('Dana cancels the class', () => actorCalled('Dana').attemptsTo(CancelTheSession(NEXT_HIIT.id)));
Then('Lena has 10 sessions on her card again, and the class has left her space', async () => {
  actorCalled('Lena');
  await untilThePage(site(FABIEN), TheCard(), includes('10 sessions'));
  await they(Ensure.that(Booking(), not(isPresent())));
});

let training = '';
const readTheSession = async (actor: Actor) => (await actor.answer(Attribute.called('data-session').of(Booking())))!;
Given('Jonas has paid online for a personal training with Léa', async () => {
  await becomesAClient('Jonas', 'Frey', 'MALE');
  await they(PayForATraining(), Navigate.to(site(FABIEN)), Wait.until(Booking(), isPresent()));
  training = await readTheSession(actorInTheSpotlight());
});
When('Dana cancels the training', () => actorCalled('Dana').attemptsTo(CancelTheSession(training)));
Then('Jonas reads that his payment is refunded', async () => {
  actorCalled('Jonas');
  await untilThePage(site(FABIEN), Text.of(Part('ul.paid li', 'what he paid online')), and(includes('Personal training'), includes('Refunded')));
  await they(Ensure.that(Booking(), not(isPresent())));
});
Then('Fabien finds the refund in his payments', () => actorCalled('Fabien').attemptsTo(
  SignIn.to(backOffice(FABIEN, '/payments'), personCalled('Fabien'), Part('[data-payments] tbody tr', 'a payment')),
  Ensure.that(Text.of(PageElements.located(By.cssContainingText('[data-payments] tbody tr', 'Jonas Frey')).first()), and(includes('Personal training'), includes('Refunded'))),
));
