import { isPresent, not } from '@serenity-js/assertions';
import { type Answerable, type AnswersQuestions, type PerformsActivities, Task, Wait } from '@serenity-js/core';
import { By, Click, Enter, PageElement, Text } from '@serenity-js/web';
import { addToTheApp, appOf } from '../../src/authenticator.ts';
import type { Person } from '../../src/people.ts';
import { Show } from './show.ts';

/** The sign-in pages' part which asks for more than a password (pta-auth/login). */

const part = (css: string, what: string) => PageElement.located(By.css(css)).describedAs(what);
export const TheCode = () => part('input[name=code]', 'the code');
export const TheKey = () => part('[data-testid=secret]', 'the key for the app');
export const AnAppOnMyPhone = () => part('a[href*="/otp/time-based/set"]', 'an app on my phone');

export const Give = (code: Answerable<string>) => Task.where('#actor gives a code of the app',
  Enter.theValue(code).into(TheCode()),
  Click.on(part('form button[type=submit]', 'the button to continue')));

/** They scan what the page shows, then sign in with it. */
class AddAnApp extends Task {
  constructor(private readonly person: Person, private readonly moment?: string) {
    super('#actor adds an authenticator app');
  }

  async performAs(actor: PerformsActivities & AnswersQuestions): Promise<void> {
    await actor.attemptsTo(Click.on(AnAppOnMyPhone()), Wait.until(TheKey(), isPresent()),
      ...(this.moment ? [Show.now(this.moment)] : []));
    const app = addToTheApp(this.person.email, await actor.answer(Text.of(TheKey())));
    await actor.attemptsTo(Give(app.first()), Wait.until(TheKey(), not(isPresent())), Wait.until(TheCode(), isPresent()));
    await actor.attemptsTo(Give(await app.code()));
  }
}

/** Who works gives their second factor after their password; the first time, they set it up: there is no way around it. */
class GiveTheSecondFactor extends Task {
  constructor(private readonly person: Person) {
    super(`#actor gives ${person.firstName}'s second factor`);
  }

  async performAs(actor: PerformsActivities & AnswersQuestions): Promise<void> {
    const app = appOf(this.person.email);
    if (!app) return actor.attemptsTo(SecondFactor.addedBy(this.person));
    await actor.attemptsTo(Wait.until(TheCode(), isPresent()));
    await actor.attemptsTo(Give(await app.code()));
  }
}

export const SecondFactor = {
  /** @param moment what the presentation says of the picture of what they scan; none: no picture */
  addedBy: (person: Person, moment?: string) => new AddAnApp(person, moment),
  givenBy: (person: Person) => new GiveTheSecondFactor(person),
};
