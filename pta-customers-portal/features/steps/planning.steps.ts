import { Given, Then, When } from '@cucumber/cucumber';
import { Ensure, equals, includes, isPresent, not } from '@serenity-js/assertions';
import { actorCalled, actorInTheSpotlight, type Activity, Wait } from '@serenity-js/core';
import { By, ExecuteScript, LastScriptExecution, Navigate, PageElement, PageElements, Text } from '@serenity-js/web';
import {
  BookTheSession, BookTheSlot, CancelTheBooking, ChooseTheTraining, IDS, LookAtThePlanning, LookAtTheSession, OnThePaymentPage,
  TheirBooking, TheSlot, WhatCanBeDone, WhatPaysForIt,
} from './planning.ts';
import { inDays, Notice, Refusal, ThePage, TheRefusal, TheTitle } from './site.ts';

const they = (...activities: Activity[]) => actorInTheSpotlight().attemptsTo(...activities);
/** The session the scenario is about. */
let session = '';

When(/^(Lena) looks at next week's sessions$/, (person: string) => actorCalled(person).attemptsTo(LookAtThePlanning.nextWeek()));
Then('she sees the Small group HIIT, and is invited to sign in to book it', () => they(
  Ensure.that(Text.of(PageElement.located(By.css(`article[data-session="${IDS['Small group HIIT']}"]`))), includes('Sign in to book')),
));

Given(/^(\w+) is looking at next week's ([^,]+?)(?:, which .*)?$/, (person: string, name: string) => {
  session = name;
  return (person === 'he' ? actorInTheSpotlight() : actorCalled(person)).attemptsTo(LookAtTheSession.nextWeek(name));
});
When(/^(?:she|he) books it$/, () => they(BookTheSession.now()));
When('she joins the waiting list', () => they(BookTheSession.waiting()));
When('she cancels her booking', () => they(CancelTheBooking.inTheDetails()));
Then(/^(?:she|he) reads "(.+)"$/, (text: string) => they(Wait.until(TheirBooking(), equals(text))));

const InMySpace = (name: string) => PageElement.located(By.css(`li.booking[data-session="${IDS[name]}"]`)).describedAs(`the ${name} in My space`);
Then('she finds it in My space', () => they(Navigate.to('/'), Wait.until(InMySpace(session), isPresent())));
Then('it is no longer in My space', () => they(
  Navigate.to('/'),
  // the others are there: the bookings were read
  Wait.until(PageElement.located(By.css('li.booking')), isPresent()),
  Ensure.that(InMySpace(session), not(isPresent())),
));

Then('he sees that his free session pays for it', () => they(
  LookAtTheSession.howToJoin(),
  Ensure.that(WhatPaysForIt(), includes('Free session: Bootcamp')),
));

When(/^(Julien) looks at the (.+) he has in a few hours$/, (person: string, name: string) =>
  actorCalled(person).attemptsTo(LookAtTheSession.fromMySpace(name)));
Then('he sees that cancellation is closed, and no way to cancel', () => they(
  Ensure.that(WhatCanBeDone(), includes("You're booked")),
  Ensure.that(WhatCanBeDone(), includes('Cancellation closed')),
  Ensure.that(PageElement.located(By.css('dialog.overview[open] pta-session-actions button')).describedAs('a button'), not(isPresent())),
));
When('he cancels in My space the Small group HIIT he has in a few hours', () => actorCalled('Julien').attemptsTo(
  CancelTheBooking.inMySpace('Annuler la réservation'),
));
Then('he is told in French that cancellations close {int} hours before', (hours: number) => they(
  Ensure.that(TheRefusal(), includes(`Les annulations ferment ${hours} heures avant la séance.`)),
));

const LeadsToTheShop = () => PageElement.located(By.css('dialog[open] [role=alert] a[href="/shop"]')).describedAs('the link to the shop');
Then('he is told that he needs a pass, and led to the shop', () => they(
  Wait.until(Refusal(), isPresent()),
  Ensure.that(TheRefusal(), includes('You need a subscription or a pass giving access to this session.')),
  Ensure.that(LeadsToTheShop(), isPresent()),
));
Then('he is told so in French, and led to the shop', () => they(
  Wait.until(Refusal(), isPresent()),
  Ensure.that(TheRefusal(), includes('Il vous faut un abonnement ou une carte donnant accès à cette séance.')),
  Ensure.that(LeadsToTheShop(), isPresent()),
));

Given(/^(\w+) is choosing a slot for a remote training next week$/, (person: string) => actorCalled(person).attemptsTo(
  ChooseTheTraining.onTheSite(),
  ChooseTheTraining.remote(1),
));
When(/^she books the slot at ([\d:]+)(?: with her pass|, which somebody has just taken)$/, (hour: string) => they(BookTheSlot.withAPass(hour)));
Then(/^she reads that it is booked, at ([\d:]+), online$/, (hour: string) => they(
  Wait.until(Text.of(Notice()), includes('It is booked')),
  Ensure.that(Text.of(Notice()), includes(hour)),
  Ensure.that(Text.of(Notice()), includes('Online')),
));
Then('she is told that it was just taken', () => they(
  Wait.until(TheRefusal(), equals('This slot was just taken: please choose another one.')),
));
Then(/^she sees the free slots again, without the one at ([\d:]+)$/, (hour: string) => they(
  Wait.until(PageElements.located(By.css('button.time')).count(), equals(3)),
  Ensure.that(TheSlot(hour), not(isPresent())),
));

When(/^he goes to pay for the slot at ([\d:]+), and (pays|leaves without paying)$/, (hour: string, then: string) => they(
  BookTheSlot.payingForIt(hour),
  then === 'pays' ? OnThePaymentPage.pay() : OnThePaymentPage.leave(),
));
Then('he reads that his training is booked', () => they(
  Wait.until(TheTitle(), equals("Thank you, it's paid")),
  Ensure.that(ThePage(), includes('Your Personal training on')),
  Ensure.that(ThePage(), includes('is booked. You paid CHF 70.00')),
));
Then('he is told that nothing was charged and that the slot is free again', () => they(
  Ensure.that(Text.of(Notice()), includes('nothing was charged and the slot is free again')),
));
Then(/^he can choose the slot at ([\d:]+) again$/, (hour: string) => they(
  ChooseTheTraining.remote(1),
  Ensure.that(TheSlot(hour), isPresent()),
));

Then('she reads which week it is, as "Week of 4 January"', () => {
  const monday = new Date(`${inDays(0)}T12:00:00Z`);
  monday.setUTCDate(monday.getUTCDate() + 8 - (monday.getUTCDay() || 7));
  const inWords = `${monday.getUTCDate()} ${monday.toLocaleString('en-GB', { month: 'long', timeZone: 'UTC' })}`;
  return they(Ensure.that(Text.of(PageElement.located(By.css('nav.weeks .week')).describedAs('the week')), equals(`Week of ${inWords}`)));
});

When(/^(\w+) asks for a training at home$/, (person: string) => actorCalled(person).attemptsTo(
  ChooseTheTraining.onTheSite(),
  ChooseTheTraining.atHome(),
));
Then('she sees the street, the postcode and the town, each in its own place', () => they(
  Ensure.that(PageElements.located(By.css('.fields input')).describedAs('the fields').count(), equals(3)),
  ExecuteScript.sync(`
    const boxes = [...document.querySelectorAll('.fields input')].map((field) => field.getBoundingClientRect());
    const over = (a, b) => a.left < b.right && b.left < a.right && a.top < b.bottom && b.top < a.bottom;
    return boxes.flatMap((a, i) => boxes.slice(i + 1).filter((b) => over(a, b))).length;`),
  Ensure.that(LastScriptExecution.result<number>().describedAs('fields over another one'), equals(0)),
));
