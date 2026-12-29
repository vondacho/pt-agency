import { equals, includes, isPresent } from '@serenity-js/assertions';
import { Task, Wait } from '@serenity-js/core';
import { Click, Enter, Navigate, Select, Text } from '@serenity-js/web';
import { FABIEN, inDays, Part, PartSaying, site } from './pages.ts';

/** What clients do on a business's site, whatever its language: nothing here reads a text of the site. */

/** pta-booking's development sessions, and in how many days they take place. */
export const NEXT_BOOTCAMP = { id: '00000000-0000-0000-0000-000000000007', days: 6 };

const Field = (name: string) => Part(`form [formcontrolname="${name}"]`, `the ${name}`);

export const CompleteTheProfile = {
  start: () => Task.where('#actor goes on to complete the profile',
    Click.on(Part('main a[href="/me/complete"]', 'the link to complete the profile')),
    Wait.until(Field('birth'), isPresent())),
  save: (gender: 'FEMALE' | 'MALE') => Task.where('#actor gives a birth date, a gender and an address',
    Enter.theValue('1992-03-04').into(Field('birth')),
    Select.value(gender).from(Field('gender')),
    Enter.theValue('Rue du Lac 3').into(Field('streetNo')),
    Enter.theValue('1003').into(Field('zip')),
    Enter.theValue('Lausanne').into(Field('city')),
    Click.on(Part('form button[type=submit]', 'the button to save')),
    Wait.until(Part('main section.subscriptions', 'the passes, in My space'), isPresent())),
};

const Details = (css: string, what: string) => Part(`dialog.overview[open] ${css}`, what);
/** Their own booking, in the session's details. */
export const TheBooking = () => Details('pta-session-actions .mine', 'their booking');

export const BookTheBootcamp = () => Task.where("#actor books next week's Bootcamp",
  Navigate.to(site(FABIEN, `/sessions?view=day&date=${inDays(NEXT_BOOTCAMP.days)}`)),
  Click.on(Part(`article[data-session="${NEXT_BOOTCAMP.id}"] .title-button`, 'the Bootcamp')),
  Click.on(Details('pta-session-actions button.is-primary', 'the button to book')),
  Wait.until(TheBooking(), isPresent()));

export const OnThePaymentPage = {
  pay: () => Task.where('#actor pays',
    Wait.until(Text.of(Part('h1', 'the title')), equals('Secure payment')),
    Click.on(PartSaying('button', 'Pay'))),
};

/** The 10-session group card, among pta-shopping's development articles. */
const CARD = 'article[data-article="50000000-0000-0000-0000-000000000004"]';
export const BuyTheGroupCard = () => Task.where('#actor buys the 10-session group card, from today',
  Navigate.to(site(FABIEN, '/shop')),
  Click.on(PartSaying(`${CARD} button`, 'Buy online')),
  Enter.theValue(inDays(0)).into(Part(`${CARD} input[type=date]`, 'the first day')),
  Click.on(PartSaying(`${CARD} button`, 'Continue to secure payment')),
  OnThePaymentPage.pay(),
  Wait.until(Text.of(Part('main h1', 'the title of the page')), includes("it's paid")));
