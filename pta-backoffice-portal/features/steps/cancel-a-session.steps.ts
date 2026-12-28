import { Given, Then, When } from '@cucumber/cucumber';
import { contain, Ensure, includes, not } from '@serenity-js/assertions';
import { actorCalled, actorInTheSpotlight } from '@serenity-js/core';
import { CancelTheSession, LookAtThePlanning, OpenTheSession, TheSessionsPlanned, TheWarning } from './planning.ts';

/** This week's, or next week's, session of that name. */
const weeks = (when: string) => (when === 'next week' ? 1 : 0);

Given(/^(Dana) is looking at (tonight|next week)'s ([^,]+), .*booked$/, (person: string, when: string, session: string) =>
  actorCalled(person).attemptsTo(OpenTheSession.called(session, weeks(when))));

When('she cancels it', () => actorInTheSpotlight().attemptsTo(CancelTheSession.sayingYes()));
When('she cancels it with the later ones', () => actorInTheSpotlight().attemptsTo(CancelTheSession.withTheLaterOnes()));
When('she starts cancelling it, then changes her mind', () => actorInTheSpotlight().attemptsTo(CancelTheSession.sayingNo()));

Then('she was told that the {int} bookings are given back, and that she must tell the clients herself', (bookings: number) =>
  actorInTheSpotlight().attemptsTo(
    Ensure.that(TheWarning(), includes(`${bookings} bookings: what they cost is given back`)),
    Ensure.that(TheWarning(), includes('not told automatically: contact them')),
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
