import { equals, includes, isPresent } from '@serenity-js/assertions';
import { type Activity, actorCalled, Task, Wait } from '@serenity-js/core';
import { Click, Enter, Navigate, Select, Text } from '@serenity-js/web';
import { CODE } from '../../src/mailbox.ts';
import { newcomer } from '../../src/people.ts';
import { CreateAnAccount, FABIEN, inDays, Part, PartSaying, site } from './pages.ts';
import { reads, Show } from './show.ts';

/** What clients do on a business's site, whatever its language: nothing here reads a text of the site. */

/** pta-booking's development sessions, and in how many days they take place. */
export const NEXT_BOOTCAMP = { id: '00000000-0000-0000-0000-000000000007', days: 6 };
/** The one that is cancelled: no other journey books it. */
export const NEXT_HIIT = { id: '00000000-0000-0000-0000-000000000008', days: 8 };
/** The one with a single seat, for who leaves and comes back: no other journey books it. */
export const LAST_BOOTCAMP = { id: '00000000-0000-0000-0000-000000000010', days: 13 };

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

/** Someone new, on Fabien Gérard's site: an account, the code of the e-mail, a profile. */
export async function becomesAClient(firstName: string, lastName: string, gender: 'FEMALE' | 'MALE'): Promise<void> {
  const person = newcomer(firstName, lastName);
  await actorCalled(firstName).attemptsTo(
    Navigate.to(site(FABIEN)),
    Wait.until(Part('main a[href^="/login"]', 'the link to sign in'), isPresent()),
    Show.now('The site, before signing in'),
    Click.on(Part('main a[href^="/login"]', 'the link to sign in')),
    CreateAnAccount.as(person),
  );
  await actorCalled(firstName).attemptsTo(
    CreateAnAccount.confirmedBy(await reads(firstName, CODE)),
    CompleteTheProfile.start(),
    CompleteTheProfile.save(gender),
    Show.now('A space of one’s own', Part('main', 'the page')),
  );
}

const Details = (css: string, what: string) => Part(`dialog.overview[open] ${css}`, what);
/** Their own booking, in the session's details. */
export const TheBooking = () => Details('pta-session-actions .mine', 'their booking');

export const Book = (session: { id: string; days: number }, name: string) => Task.where(`#actor books ${name}`,
  Navigate.to(site(FABIEN, `/sessions?view=day&date=${inDays(session.days)}`)),
  Click.on(Part(`article[data-session="${session.id}"] .title-button`, name)),
  Wait.until(Details('pta-session-actions button.is-primary', 'the button to book'), isPresent()),
  Show.the(Details('pta-session-actions button.is-primary', 'the button to book'), 'The session'),
  Click.on(Details('pta-session-actions button.is-primary', 'the button to book')),
  Wait.until(TheBooking(), isPresent()),
  Show.the(TheBooking(), 'Booked'));
export const BookTheBootcamp = () => Book(NEXT_BOOTCAMP, "next week's Bootcamp");

export const PayAndComeBack = () => Task.where('#actor pays',
  Wait.until(Text.of(Part('h1', 'the title')), equals('Secure payment')),
  Show.now('Paying'),
  Click.on(PartSaying('button', 'Pay')),
  Wait.until(Text.of(Part('main h1', 'the title of the page')), includes("it's paid")),
  Show.now('Paid', Part('main', 'the page')));

/** Cards of pta-shopping's development articles. */
const buy = (card: string, name: string) => Task.where(`#actor buys the ${name}, from today`,
  Navigate.to(site(FABIEN, '/shop')),
  Click.on(PartSaying(`${card} button`, 'Buy online')),
  Enter.theValue(inDays(0)).into(Part(`${card} input[type=date]`, 'the first day')),
  Show.the(Part(card, 'the card'), 'Choosing the card'),
  Click.on(PartSaying(`${card} button`, 'Continue to secure payment')),
  PayAndComeBack());
export const BuyTheGroupCard = () => buy('article[data-article="50000000-0000-0000-0000-000000000004"]', '10-session group card');
export const BuyTheTrainingCard = () => buy('article[data-article="50000000-0000-0000-0000-000000000002"]', 'card of 10 personal trainings');

/** Next week's Tuesday, or a day after it: Léa works on weekdays. */
export const nextTuesday = (later = 0) => inDays(9 - (new Date().getDay() || 7) + later);
const TheTraining = () => Part('button.choice[data-service="10000000-0000-0000-0000-000000000001"]', 'the personal training');

/** A personal training at that place, and next week's free times. */
export const AskForATraining = (where: 'HOME' | 'REMOTE' | 'GYM', ...more: Activity[]) => Task.where(`#actor asks for a personal training: ${where}`,
  Navigate.to(site(FABIEN, '/book')),
  Click.on(TheTraining()),
  Click.on(Part(`button.choice[data-format="${where}"]`, 'the place')),
  ...more,
  Click.on(Part('nav.weeks button:last-child', 'next week')));

/** The first of Léa's free slots of that day, by video. */
export const PayForATraining = () => Task.where('#actor pays for a personal training, in a free slot',
  AskForATraining('REMOTE'),
  Click.on(Part(`button.time:first-child[data-start^="${nextTuesday()}"]`, "Tuesday's first free slot")),
  Show.now('Choosing a time'),
  Click.on(Part('button.pay', 'the button to pay')),
  PayAndComeBack());
