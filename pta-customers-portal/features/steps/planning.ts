import { equals, includes, isPresent } from '@serenity-js/assertions';
import { Task, Wait } from '@serenity-js/core';
import { By, Click, Navigate, PageElement, PageElements, Text } from '@serenity-js/web';
import { Button, inDays, Refusal, TheTitle } from './site.ts';

/** The planning, as clients go through it; a session's details, where they book. */

/** The sessions of pta-booking's examples that clients book, by when they take place. */
export const IDS: Record<string, string> = {
  'Bootcamp': 'ec000000-0000-0000-0000-000000000008',
  'Small group HIIT': 'ec000000-0000-0000-0000-000000000004',
  'Mobility & stretching': 'ec000000-0000-0000-0000-000000000009',
};

const Details = () => PageElement.located(By.css('dialog.overview[open] pta-session-actions')).describedAs("the session's details");
const InDetails = (name: string) => PageElement.located(By.cssContainingText('dialog.overview[open] button', name)).describedAs(`"${name}"`);

/** What the client's own booking is, in the session's details. */
export const TheirBooking = () => Text.of(PageElement.located(By.css('dialog.overview[open] pta-session-actions .mine')).describedAs('their booking'));
export const WhatCanBeDone = () => Text.of(Details());
export const WhatPaysForIt = () => Text.of(PageElements.located(By.css('dialog.overview[open] .conditions dd')).describedAs('the conditions').first());

export const LookAtThePlanning = {
  nextWeek: () => Task.where("#actor looks at next week's sessions",
    Navigate.to(`/sessions?view=day&date=${inDays(7)}`),
    Wait.until(PageElement.located(By.css('pta-day-view article')), isPresent())),
};

export const LookAtTheSession = {
  nextWeek: (name: string) => Task.where(`#actor looks at next week's ${name}`,
    LookAtThePlanning.nextWeek(),
    Click.on(PageElement.located(By.css(`article[data-session="${IDS[name]}"] .title-button`)).describedAs(`the ${name}`)),
    Wait.until(Details(), isPresent())),
  fromMySpace: (name: string) => Task.where(`#actor opens the ${name} from My space`,
    Navigate.to('/'),
    Click.on(PageElement.located(By.cssContainingText('li.booking a.title', name)).describedAs(`the ${name}`)),
    Wait.until(Details(), isPresent())),
  howToJoin: () => Task.where('#actor reads how to join', 
    Click.on(InDetails('How to join')),
    Wait.until(PageElement.located(By.css('dialog.overview[open] .conditions')).describedAs('the conditions'), isPresent())),
};

export const BookTheSession = {
  now: () => Task.where('#actor books the session', Click.on(BookButton())),
  waiting: () => Task.where('#actor joins the waiting list', Click.on(InDetails('Join waiting list'))),
};
const BookButton = () => PageElement.located(By.css('dialog.overview[open] pta-session-actions button.is-primary')).describedAs('the button to book');

export const CancelTheBooking = {
  inTheDetails: () => Task.where('#actor cancels their booking',
    Click.on(InDetails('Cancel booking')),
    // it can be booked again
    Wait.until(BookButton(), isPresent())),
  inMySpace: (label: string) => Task.where('#actor cancels their booking in My space',
    Navigate.to('/'),
    Click.on(Button(label)),
    Wait.until(Refusal(), isPresent())),
};

/** Booking a training: what, where, when. */

const Slot = (hour: string) => PageElement.located(By.cssContainingText('button.time', hour)).describedAs(`the slot at ${hour}`);
export const TheSlot = Slot;

export const ChooseTheTraining = {
  /** @param weeks to look ahead */
  remote: (weeks: number) => Task.where('#actor chooses a remote training',
    // where they are already when back from the payment page
    Click.on(PageElement.located(By.css('button.choice[data-service]')).describedAs('the personal training')),
    Click.on(PageElement.located(By.css('button.choice[data-format="REMOTE"]')).describedAs('remote')),
    ...Array.from({ length: weeks }, () => Click.on(PageElement.located(By.css('nav.weeks button:last-child')).describedAs('next week'))),
    Wait.until(Slot('14:00'), isPresent())),
  atHome: () => Task.where('#actor chooses a training at home',
    Click.on(PageElement.located(By.css('button.choice[data-service]')).describedAs('the personal training')),
    Click.on(PageElement.located(By.css('button.choice[data-format="HOME"]')).describedAs('at home')),
    Wait.until(PageElement.located(By.css('.fields input')).describedAs('the address'), isPresent())),
  onTheSite: () => Task.where('#actor goes to book a training',
    Navigate.to('/book'),
    Wait.until(TheTitle(), equals('Book a session'))),
};

export const BookTheSlot = {
  withAPass: (hour: string) => Task.where(`#actor books the slot at ${hour} with their pass`,
    Click.on(Slot(hour)),
    Click.on(Button('Book with my pass'))),
  payingForIt: (hour: string) => Task.where(`#actor goes to pay for the slot at ${hour}`,
    Click.on(Slot(hour)),
    Click.on(PageElement.located(By.css('button.pay')).describedAs('the button to pay'))),
};

export const OnThePaymentPage = {
  pay: () => Task.where('#actor pays',
    Wait.until(Text.of(PageElement.located(By.css('h1')).describedAs('the title')), equals('Secure payment')),
    Click.on(PageElement.located(By.cssContainingText('a', 'Pay')).describedAs('Pay'))),
  goBack: () => Task.where('#actor goes back without paying',
    Wait.until(Text.of(PageElement.located(By.css('h1')).describedAs('the title')), equals('Secure payment')),
    Click.on(PageElement.located(By.cssContainingText('a', 'Back')).describedAs('Back'))),
  leave: () => Task.where('#actor leaves without paying',
    Wait.until(Text.of(PageElement.located(By.css('h1')).describedAs('the title')), equals('Secure payment')),
    Click.on(PageElement.located(By.cssContainingText('a', 'Back')).describedAs('Back')),
    Wait.until(Text.of(PageElement.located(By.css('main')).describedAs('the page')), includes('ayment cancelled'))),
};
