import { includes, isPresent } from '@serenity-js/assertions';
import { actorInTheSpotlight, type Activity, type Answerable, Duration, type Expectation, Task, Wait } from '@serenity-js/core';
import { By, Click, Enter, Navigate, PageElement, Text } from '@serenity-js/web';
import { type Person, works } from '../../src/people.ts';
import { SecondFactor } from './second-factor.ts';

/** The portals, each at its port, and what their pages have in common. */

const at = (port: number) => (business: string, path = '/') => `http://${business}.localhost:${port}${path}`;
export const site = at(8081);
export const backOffice = at(8085);
export const workspace = at(8087);
export const console = 'http://localhost:8088';
export const FABIEN = 'fabien-gerard';

export const they = (...activities: Activity[]) => actorInTheSpotlight().attemptsTo(...activities);

/** The day at home, not in UTC: the services count that way. */
export const inDays = (days: number) => {
  const day = new Date();
  day.setDate(day.getDate() + days);
  return [day.getFullYear(), day.getMonth() + 1, day.getDate()].map((n) => String(n).padStart(2, '0')).join('-');
};

export const Part = (css: string, what: string) => PageElement.located(By.css(css)).describedAs(what);
export const PartSaying = (css: string, text: string) => PageElement.located(By.cssContainingText(css, text)).describedAs(`"${text}"`);
export const TheTitle = () => Text.of(Part('main h1', 'the title of the page'));
/** Everything the page says; the space of an amount, which keeps it on one line, as any other. */
export const ThePage = () => Text.of(Part('main', 'the page')).replaceAll('\u00a0', ' ').describedAs('what the page says');

const send = () => Click.on(Part('form button[type=submit]', 'the button to continue'));

/** On the sign-in pages of the platform (pta-auth/login), in the business's colours. */
export const SignIn = {
  as: (person: Person) => Task.where(`#actor signs in as ${person.firstName}`,
    Wait.until(Part('input[name=loginName]', 'the address'), isPresent()),
    Enter.theValue(person.email).into(Part('input[name=loginName]', 'the address')),
    Enter.theValue(person.password).into(Part('input[name=password]', 'the password')),
    send()),
  /** Signed in already, with a password alone, where more is needed: they pick their account, and give it once more. */
  again: (person: Person) => Task.where(`#actor gives ${person.firstName}'s password again`,
    Click.on(PartSaying('button', person.email)),
    Wait.until(Part('input[name=password]', 'the password'), isPresent()),
    Enter.theValue(person.password).into(Part('input[name=password]', 'the password')),
    send()),
  /** @param arrived what tells that they are in */
  to: (address: string, person: Person, arrived: PageElement | ReturnType<typeof Part>) => Task.where(`#actor signs in to ${address}`,
    Navigate.to(address),
    SignIn.as(person),
    ...(works(person) ? [SecondFactor.givenBy(person)] : []),
    Wait.until(arrived, isPresent())),
};

/** What one service tells another takes a moment to reach the page: opened again until it is there. */
export async function untilThePage(address: string, says: Answerable<string>, expected: Expectation<string>): Promise<void> {
  for (let left = 10; ; left--) {
    try {
      return await they(Navigate.to(address), Wait.upTo(Duration.ofSeconds(3)).until(says, expected));
    } catch (failure) {
      if (left === 0) throw failure;
    }
  }
}

/** From the link of an invitation to work somewhere. */
export const ChooseAPassword = {
  as: (person: Person) => Task.where('#actor chooses a password',
    // the code of the link is there already
    Wait.until(Part('input[name=code]', 'the code'), isPresent()),
    send(),
    Click.on(Part('a[href*="/password/set"]', 'a password, among the ways to sign in')),
    Wait.until(Part('input[name=confirmPassword]', 'the password again'), isPresent()),
    Enter.theValue(person.password).into(Part('input[name=password]', 'the password')),
    Enter.theValue(person.password).into(Part('input[name=confirmPassword]', 'the password again')),
    send(),
    // the page before has their name for a title too
    Wait.until(Text.of(Part('h1', 'the title')), includes(`Welcome ${person.firstName}`))),
};

/** Up to the code they get by e-mail, which is read apart. */
export const CreateAnAccount = {
  as: (person: Person) => Task.where(`#actor creates an account for ${person.email}`,
    Click.on(Part('a[href*="/register"]', 'the link to create an account')),
    Enter.theValue(person.firstName).into(Part('input[name=firstname]', 'the first name')),
    Enter.theValue(person.lastName).into(Part('input[name=lastname]', 'the last name')),
    Enter.theValue(person.email).into(Part('input[name=email]', 'the address')),
    send(),
    Wait.until(Part('input[name=confirmPassword]', 'the password again'), isPresent()),
    Enter.theValue(person.password).into(Part('input[name=password]', 'the password')),
    Enter.theValue(person.password).into(Part('input[name=confirmPassword]', 'the password again')),
    send(),
    Wait.until(Part('input[name=code]', 'the code'), isPresent())),
  confirmedBy: (code: string) => Task.where('#actor gives the code of the e-mail',
    Enter.theValue(code).into(Part('input[name=code]', 'the code')),
    send(),
    Wait.until(Part('main a[href="/me/complete"]', 'the link to complete the profile'), isPresent())),
};
