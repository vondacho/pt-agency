import { Given, Then, When } from '@cucumber/cucumber';
import { contain, Ensure, equals, includes, isPresent, not } from '@serenity-js/assertions';
import { actorCalled, actorInTheSpotlight, Wait } from '@serenity-js/core';
import { By, PageElement, Text } from '@serenity-js/web';
import {
  CancelTheSession, ChangeTheSession, LookAtThePlanning, OpenTheSession, TheDialog, TheNotice, TheRefusal, TheSessionsPlanned, whatWasSaid,
} from './planning.ts';

/** This week's, or next week's, session of that name. */
const weeks = (when: string) => (when === 'next week' ? 1 : 0);

Given(/^(Dana) is looking at (tonight|next week)'s ([^,]+), .*booked$/, (person: string, when: string, session: string) =>
  actorCalled(person).attemptsTo(OpenTheSession.called(session, weeks(when))));

When('she cancels it', () => actorInTheSpotlight().attemptsTo(CancelTheSession.sayingYes()));
When('she cancels it with the later ones, with the word {string}', (word: string) => actorInTheSpotlight().attemptsTo(CancelTheSession.withTheLaterOnes(word)));
When('she starts cancelling it, then changes her mind', () => actorInTheSpotlight().attemptsTo(CancelTheSession.sayingNo()));

const GivenBack = (bookings: number) => Ensure.that(whatWasSaid(), includes(`${bookings} bookings: what they cost is given back`));
const ToldByEmail = () => Ensure.that(whatWasSaid(), includes('The clients are told by e-mail'));
Then('she was told that the {int} bookings are given back', (bookings: number) => actorInTheSpotlight().attemptsTo(GivenBack(bookings)));
Then('she was told that the {int} bookings are given back, and that the clients are told by e-mail', (bookings: number) =>
  actorInTheSpotlight().attemptsTo(
    Wait.until(Text.of(PageElement.located(By.css('main h1')).describedAs('the title of the page')), equals('Sessions')),
    GivenBack(bookings), ToldByEmail()));
Then('she was told that the clients are told by e-mail', () => actorInTheSpotlight().attemptsTo(ToldByEmail()));
Then('she reads that the word holds a link', () => actorInTheSpotlight().attemptsTo(Wait.until(TheRefusal(), includes('holds a link'))));

// moving one
When('she moves it to 19:00, with the word {string}', (word: string) => actorInTheSpotlight().attemptsTo(ChangeTheSession.toTheHour('19:00', '20:00', word)));
When('she changes its note only', () => actorInTheSpotlight().attemptsTo(ChangeTheSession.note('Bring a towel')));
Then('the session is saved', () => actorInTheSpotlight().attemptsTo(Wait.until(TheNotice(), includes('is saved'))));
Then('the session is saved, without a question', () => actorInTheSpotlight().attemptsTo(
  Wait.until(TheNotice(), includes('is saved')),
  Ensure.that(TheDialog(), not(isPresent())),
));

Then(/^tonight's (.+) is no longer in the planning$/, (session: string) => actorInTheSpotlight().attemptsTo(
  LookAtThePlanning.ofTheWeek(0),
  // the others are there: the planning was read
  Ensure.that(TheSessionsPlanned(), contain('Mobility & stretching')),
  Ensure.that(TheSessionsPlanned(), not(contain(session))),
));

Then(/^(?:tonight's|the) (.+) is still in (?:the|this week's) planning$/, (session: string) => actorInTheSpotlight().attemptsTo(
  LookAtThePlanning.ofTheWeek(0),
  Ensure.that(TheSessionsPlanned(), contain(session)),
));

Then('it is no longer in the planning of the two weeks after', () => actorInTheSpotlight().attemptsTo(
  LookAtThePlanning.ofTheWeek(1),
  Ensure.that(TheSessionsPlanned(), not(contain('Small group HIIT'))),
  LookAtThePlanning.ofTheWeek(2),
  Ensure.that(TheSessionsPlanned(), not(contain('Small group HIIT'))),
));
