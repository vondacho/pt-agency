import { Given, Then, When } from '@cucumber/cucumber';
import { Ensure, includes, isPresent, not } from '@serenity-js/assertions';
import { actorCalled, Task, Wait } from '@serenity-js/core';
import { BrowseTheWebWithPlaywright, type PlaywrightPage } from '@serenity-js/playwright';
import { Click, ModalDialog, Navigate, Text } from '@serenity-js/web';
import { execFileSync } from 'node:child_process';
import { fileURLToPath } from 'node:url';
import { appOf, loseTheApp } from '../../src/authenticator.ts';
import { personCalled } from '../../src/people.ts';
import { backOffice, console as platformConsole, FABIEN, Part, PartSaying, SignIn, site, they } from './pages.ts';
import { AnAppOnMyPhone, Give, SecondFactor, TheCode } from './second-factor.ts';
import { reads, Show } from './show.ts';

const LUCIA = 'lucia-nunez';
const TheSite = () => Part('app-root main h1', 'the site');
const TheApp = () => Part('li[data-factor=app]', 'the app, among their second factors');
/** From the site, as from each portal: the sign-in pages then know where one comes from. */
const TheirSecondFactor = () => Navigate.to(site(FABIEN, '/second-factor'));
const SignInOn = (business: string, name: string) => Task.where(`#actor signs in on ${business}'s site, with their password`,
  Navigate.to(site(business, '/login')),
  SignIn.as(personCalled(name)));

/** On another computer: nobody is signed in there. */
const onAnotherComputer = async (name: string) => {
  const actor = actorCalled(name);
  const page = await (actor.abilityTo(BrowseTheWebWithPlaywright).currentPage() as Promise<PlaywrightPage>);
  await (await page.nativePage()).context().clearCookies();
  return actor;
};
const carolsApp = () => appOf(personCalled('Carol').email)!;

Given("Carol signs in on Fabien Gérard's site with her password alone", () => actorCalled('Carol').attemptsTo(
  SignInOn(FABIEN, 'Carol'),
  Wait.until(TheSite(), isPresent()),
));

When('she adds an authenticator app to her account', () => they(
  TheirSecondFactor(),
  SecondFactor.addedBy(personCalled('Carol'), 'What her app scans'),
  Wait.until(TheApp(), isPresent()),
  Show.the(TheApp(), 'It is there'),
));

Then('her next sign-in asks for a code of her app, and a wrong one does not let her in', async () => {
  await (await onAnotherComputer('Carol')).attemptsTo(
    SignInOn(FABIEN, 'Carol'),
    Wait.until(TheCode(), isPresent()),
    Give(carolsApp().wrong()),
    Wait.until(Part('[data-testid=error]', 'that the code is wrong'), isPresent()),
  );
});

Then('she gets in with the right one', async () => {
  await they(Give(await carolsApp().code()), Wait.until(TheSite(), isPresent()));
});

When('she removes the app from her account', async () => {
  await they(
    TheirSecondFactor(),
    Click.on(Part('li[data-factor=app] a', 'the link to remove it')),
    Click.on(Part('[data-testid=remove-button]', 'the button to remove it')),
    Wait.until(Part('[role=status]', 'that it is removed'), isPresent()),
  );
  loseTheApp(personCalled('Carol').email);
});

Then('her password is enough again', async () => {
  await (await onAnotherComputer('Carol')).attemptsTo(
    SignInOn(FABIEN, 'Carol'),
    Wait.until(TheSite(), isPresent()),
    Ensure.that(TheCode(), not(isPresent())),
  );
});

Given('Lucia signs in on her own site with her password alone', () => actorCalled('Lucia').attemptsTo(
  SignInOn(LUCIA, 'Lucia'),
  Wait.until(TheSite(), isPresent()),
));

When('she opens her back office', () => they(
  Navigate.to(backOffice(LUCIA, '/team')),
  // signed in already, with her password alone: that is not enough here
  SignIn.again(personCalled('Lucia')),
));

Then('she has to set up a second factor: there is no way around it', () => they(
  Wait.until(AnAppOnMyPhone(), isPresent()),
  Ensure.that(Part('[data-testid=reset-button]', 'a button to skip it'), not(isPresent())),
));

When('she adds the app of her phone', () => they(SecondFactor.addedBy(personCalled('Lucia'), 'What her app scans')));
Then('she is in her back office', () => they(Wait.until(PartSaying('[data-team] tbody tr', 'Lucia'), isPresent())));

When('Lucia loses her phone, and Olga resets her second factor', async () => {
  const { email } = personCalled('Lucia');
  const TheButton = () => Part('button[data-second-factor]', '"Reset second factor"').of(PartSaying('[data-people] tbody tr', email));
  loseTheApp(email);
  await actorCalled('Olga').attemptsTo(
    SignIn.to(`${platformConsole}/businesses/${LUCIA}`, personCalled('Olga'), TheButton()),
    ModalDialog.acceptNext(),
    Click.on(TheButton()),
    Wait.until(Text.of(Part('main [role=status]', 'the notice')), includes('was told by e-mail')),
    Show.the(Part('main [role=status]', 'the notice')),
  );
});

Then('Lucia reads in an e-mail that it was removed', () => reads('Lucia', /(Votre second facteur a été retiré|Le second facteur de votre compte)/).then(() => undefined));

Then('at her next sign-in she sets up a new one', async () => {
  await (await onAnotherComputer('Lucia')).attemptsTo(
    Navigate.to(backOffice(LUCIA, '/team')),
    SignIn.as(personCalled('Lucia')),
    Wait.until(AnAppOnMyPhone(), isPresent()),
  );
});

const TheBusinesses = () => Part('app-root main h1', 'the console');
Given("Olga signs in to the console, with a code of her phone's app", () => actorCalled('Olga').attemptsTo(
  SignIn.to(platformConsole, personCalled('Olga'), TheBusinesses()),
));

When('she loses her phone, and nobody else can let her in', () => loseTheApp(personCalled('Olga').email));

/** As the playbook tells (deploy/PLAYBOOK.md, section 17), with the setup account's token. */
Then('she is let in again from the server', () => {
  const root = fileURLToPath(new URL('../../..', import.meta.url));
  const said = execFileSync('npx', ['tsx', 'pta-auth/zitadel/setup/lost-phone.ts', personCalled('Olga').email], {
    cwd: root,
    encoding: 'utf8',
    env: { ...process.env, ZITADEL_URL: 'http://localhost:8180', ZITADEL_TOKEN_FILE: 'pta-auth/target/zitadel-bootstrap/setup.pat' },
  });
  return they(Ensure.that(said, includes('was removed')));
});

Then('at her next sign-in to the console she sets up a new one', async () => {
  await (await onAnotherComputer('Olga')).attemptsTo(
    Navigate.to(platformConsole),
    SignIn.as(personCalled('Olga')),
    Wait.until(AnAppOnMyPhone(), isPresent()),
  );
});
