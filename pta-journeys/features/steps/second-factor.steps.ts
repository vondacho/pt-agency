import { Given, Then, When } from '@cucumber/cucumber';
import { Ensure, isPresent, not } from '@serenity-js/assertions';
import { actorCalled, Task, Wait } from '@serenity-js/core';
import { BrowseTheWebWithPlaywright, type PlaywrightPage } from '@serenity-js/playwright';
import { Click, Enter, Navigate, Text } from '@serenity-js/web';
import { Authenticator } from '../../src/authenticator.ts';
import { personCalled } from '../../src/people.ts';
import { FABIEN, Part, SignIn, site, they } from './pages.ts';
import { Show } from './show.ts';

/** On the sign-in site, for all the portals; it knows where one comes from. */
const MINE = `http://localhost:8180/ui/v2/login/second-factor?business=${FABIEN}&portal=WWW`;
const TheSite = () => Part('app-root main h1', 'the site');
const TheCode = () => Part('input[name=code]', 'the code');
const TheKey = () => Part('[data-testid=secret]', 'the key for the app');
const TheApp = () => Part('li[data-factor=app]', 'the app, among their second factors');
const Give = (code: string) => Task.where('#actor gives a code of the app',
  Enter.theValue(code).into(TheCode()),
  Click.on(Part('form button[type=submit]', 'the button to continue')));

let app: Authenticator;

/** On another computer: nobody is signed in there. */
const signsInElsewhere = async (name: string) => {
  const actor = actorCalled(name);
  const page = await (actor.abilityTo(BrowseTheWebWithPlaywright).currentPage() as Promise<PlaywrightPage>);
  await (await page.nativePage()).context().clearCookies();
  await actor.attemptsTo(Navigate.to(site(FABIEN, '/login')), SignIn.as(personCalled(name)));
};

Given('Carol signs in on Fabien Gérard\'s site with her password alone', () => actorCalled('Carol').attemptsTo(
  Navigate.to(site(FABIEN, '/login')),
  SignIn.as(personCalled('Carol')),
  Wait.until(TheSite(), isPresent()),
));

When('she adds an authenticator app to her account', async () => {
  await they(
    Navigate.to(MINE),
    Click.on(Part('a[href*="/otp/time-based/set"]', 'an app on her phone')),
    Wait.until(TheKey(), isPresent()),
    Show.now('What her app scans'),
  );
  app = new Authenticator(await actorCalled('Carol').answer(Text.of(TheKey())));
  // given once to add it, and once more as at a sign-in
  await they(Give(await app.code()), Wait.until(TheKey(), not(isPresent())), Wait.until(TheCode(), isPresent()));
  await they(Give(await app.code()), Wait.until(TheApp(), isPresent()), Show.the(TheApp(), 'It is there'));
});

Then('her next sign-in asks for a code of her app, and a wrong one does not let her in', async () => {
  await signsInElsewhere('Carol');
  await they(
    Wait.until(TheCode(), isPresent()),
    Give(app.wrong()),
    Wait.until(Part('[data-testid=error]', 'that the code is wrong'), isPresent()),
  );
});

Then('she gets in with the right one', async () => {
  await they(Give(await app.code()), Wait.until(TheSite(), isPresent()));
});

When('she removes the app from her account', async () => {
  await they(
    Navigate.to(MINE),
    Click.on(Part('li[data-factor=app] a', 'the link to remove it')),
    Click.on(Part('[data-testid=remove-button]', 'the button to remove it')),
    Wait.until(Part('[role=status]', 'that it is removed'), isPresent()),
  );
});

Then('her password is enough again', async () => {
  await signsInElsewhere('Carol');
  await they(Wait.until(TheSite(), isPresent()), Ensure.that(TheCode(), not(isPresent())));
});
