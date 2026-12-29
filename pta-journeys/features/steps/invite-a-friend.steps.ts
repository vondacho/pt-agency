import { Given, Then, When } from '@cucumber/cucumber';
import { Ensure, includes, isPresent, not } from '@serenity-js/assertions';
import { actorCalled, Check, Wait } from '@serenity-js/core';
import { By, Click, Enter, isSelected, Navigate, PageElement, Select, Text } from '@serenity-js/web';
import { codeSentTo, readInTheMail } from '../../src/mailbox.ts';
import { newcomer, personCalled } from '../../src/people.ts';
import { BookTheBootcamp, CompleteTheProfile } from './clients.ts';
import { backOffice, CreateAnAccount, FABIEN, Part, PartSaying, SignIn, site, they, ThePage, TheTitle } from './pages.ts';
import { people } from './setup.ts';

const Offered = (session: string) => PageElement.located(By.css('input')).of(PartSaying('[data-settings] fieldset label', session)).describedAs(`the ${session}`);
const ClientsMay = () => Part('[data-settings] input[name=clientsMayInvite]', 'whether clients may invite');
/** Ticked, whether it was already or not. */
const Tick = (box: PageElement | ReturnType<typeof Part>) => Check.whether(box, not(isSelected())).andIfSo(Click.on(box));

Given('Fabien has chosen the sessions that may be offered, and lets his clients invite', () => actorCalled('Fabien').attemptsTo(
  SignIn.to(backOffice(FABIEN, '/invitations'), personCalled('Fabien'), Offered('Bootcamp')),
  Tick(Offered('Bootcamp')),
  Tick(Offered('Small group hiit')),
  Tick(ClientsMay()),
  Click.on(Part('[data-settings] button[type=submit]', 'the button to save')),
  Wait.until(Part('main p.message.is-ok', 'that it is saved'), isPresent()),
));

const Invite = (css: string, what: string) => Part(`pta-invite-panel ${css}`, what);
When('Alice invites Paul, in French', () => {
  const paul = newcomer('Paul', 'Aubert');
  people.speaks('Paul', 'fr');
  return actorCalled('Alice').attemptsTo(
    SignIn.to(site(FABIEN, '/login'), personCalled('Alice'), Invite('form', 'the invitation')),
    Enter.theValue(paul.email).into(Invite('input[type=email]', 'the address')),
    Select.value('fr').from(Invite('select[name=language]', 'the language')),
    Click.on(Invite('button[type=submit]', 'the button to send')),
    Wait.until(Text.of(Invite('[role=status]', 'the answer')), includes(`Invitation sent to ${paul.email}.`)),
  );
});

Then('Paul gets an e-mail in French', () => readInTheMail(personCalled('Paul').email, /Alice vous invite/).then(() => undefined));

When('he opens its link, creates his account and chooses the Bootcamp as his free session', async () => {
  const paul = personCalled('Paul');
  const link = await readInTheMail(paul.email, /(http:\/\/fabien-gerard\.localhost:8081\/invitation#[\w-]+)/);
  await actorCalled('Paul').attemptsTo(
    Navigate.to(link),
    Wait.until(TheTitle(), includes('Alice vous invite')),
    Ensure.that(ThePage(), includes('Bootcamp')),
    Click.on(Part('main a[href^="/login"]', 'the way to an account')),
    CreateAnAccount.as(paul),
  );
  await they(
    CreateAnAccount.confirmedBy(await codeSentTo(paul.email)),
    CompleteTheProfile.start(),
    Click.on(PartSaying('.gift[role=radiogroup] label', 'Bootcamp')),
    CompleteTheProfile.save('MALE'),
    Wait.until(Text.of(Part('pta-invitation-notice [role=status]', 'what became of the invitation')), includes('Votre séance offerte est prête')),
  );
});
When("he books next week's Bootcamp with it", () => they(BookTheBootcamp()));

Then('Alice sees that whoever she invited has registered', () => actorCalled('Alice').attemptsTo(
  Navigate.to(site(FABIEN)),
  Wait.until(Text.of(Invite('li:first-child', 'her latest invitation')), includes('Registered')),
));
