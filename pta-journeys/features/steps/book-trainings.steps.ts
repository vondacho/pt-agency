import { Given, Then, When } from '@cucumber/cucumber';
import { and, Ensure, equals, includes, isPresent, not } from '@serenity-js/assertions';
import { actorCalled, Task, Wait } from '@serenity-js/core';
import { By, Click, Navigate, PageElements, Select, Text, Value } from '@serenity-js/web';
import { personCalled } from '../../src/people.ts';
import { AskForATraining, becomesAClient, BuyTheTrainingCard, nextTuesday } from './clients.ts';
import { FABIEN, Part, PartSaying, SignIn, site, they, workspace } from './pages.ts';
import { Show, unseen } from './show.ts';

const TheCard = () => PartSaying('li.subscription', 'Personal training 10x');
/** An hour of next week's Tuesday, or of a day after it, among the free ones. */
const Free = (time: string, later = 0) => Part(`button.time[data-start^="${nextTuesday(later)}T${time}"]`, `${time}, free`);
const Where = () => Part('section[aria-labelledby=step-where]', 'the place');
const Times = () => Part('section[aria-labelledby=step-when]', 'the free times');

const BookIt = (time: string, later = 0) => Task.where(`#actor books it at ${time}, with the card`,
  Click.on(Free(time, later)),
  Show.the(Free(time, later), 'Choosing a time'),
  Click.on(Part('section.confirm button.is-primary', 'the button to book')),
  Wait.until(Part('.panel.done', 'that it is booked'), isPresent()),
  Show.the(Part('.panel.done', 'that it is booked'), 'Booked'));

Given('Emma has bought the card of 10 personal trainings', async () => {
  await unseen(async () => {
    await becomesAClient('Emma', 'Keller', 'FEMALE');
    await they(BuyTheTrainingCard());
  });
  await they(Navigate.to(site(FABIEN)), Wait.until(Text.of(TheCard()), includes('10 sessions')), Show.the(TheCard()));
});

When('she asks for a training at home, at her address in Lausanne', () => they(
  // the address of her profile
  AskForATraining('HOME', Wait.until(Value.of(Part('input[autocomplete=postal-code]', 'the postcode')), equals('1003')), Show.the(Where())),
));
Then('she sees when Léa is free, day by day', () => they(
  Wait.until(Free('10:00'), isPresent()),
  Ensure.that(PageElements.located(By.css('.days .day')).count(), equals(6)),
  Show.now(undefined, Times()),
));
When('she books next Tuesday at 10:00', () => they(BookIt('10:00')));
Then('the times too close to it are no longer offered: Léa needs {int} minutes between two sessions', (_: number) => they(
  AskForATraining('HOME'),
  Wait.until(Free('08:30'), isPresent()),
  ...['09:00', '09:30', '10:00', '10:30', '11:00'].map((time) => Ensure.that(Free(time), not(isPresent()))),
  Ensure.that(Free('14:00'), isPresent()),
  Show.the(Part(`.day:has([data-start^="${nextTuesday()}"])`, 'next Tuesday')),
));

When('she books another one online on Wednesday, and one at the gym on Thursday', () => they(
  AskForATraining('REMOTE'),
  BookIt('18:00', 1),
  AskForATraining('GYM', Select.option('Operhythm studio').from(Part('section[aria-labelledby=step-where] select', 'the gym')), Show.the(Where(), 'At the gym')),
  BookIt('17:00', 2),
));
const PLACES = and(includes('Rue du Lac 3'), includes('Online'), includes('Operhythm studio'));
Then('her space shows the three trainings, each with its place', () => they(
  Navigate.to(site(FABIEN)),
  Wait.until(PageElements.located(By.css('li.booking')).count(), equals(3)),
  Ensure.that(Text.of(Part('ul:has(> li.booking)', 'her bookings')), PLACES),
  Show.the(Part('ul:has(> li.booking)', 'her bookings')),
));
const HerWeek = () => Part('main table.sessions', 'her sessions of the week');
Then('Léa finds them in her agenda, each with its place', () => actorCalled('Léa').attemptsTo(
  SignIn.to(workspace(FABIEN, `/agenda?date=${nextTuesday()}`), personCalled('Léa'), Part('.views', 'day, week or month')),
  Click.on(PartSaying('.views button', 'Week')),
  Wait.until(Text.of(HerWeek()), PLACES),
  Show.the(HerWeek()),
));
