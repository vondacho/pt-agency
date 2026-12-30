import { Given, Then, When } from '@cucumber/cucumber';
import { and, Ensure, includes, isPresent } from '@serenity-js/assertions';
import { actorCalled, Wait } from '@serenity-js/core';
import { By, Click, Navigate, PageElement, Text } from '@serenity-js/web';
import { personCalled } from '../../src/people.ts';
import { becomesAClient, BookTheBootcamp, BuyTheGroupCard, NEXT_BOOTCAMP } from './clients.ts';
import { backOffice, FABIEN, inDays, Part, PartSaying, SignIn, site, they, ThePage, workspace } from './pages.ts';
import { Show } from './show.ts';

Given("Nina has created her account on Fabien Gérard's site, with the code she got by e-mail", () => becomesAClient('Nina', 'Berger', 'FEMALE'));

When('she buys the 10-session group card, and pays', () => they(BuyTheGroupCard(), Ensure.that(ThePage(), includes('CHF 220.00'))));
When("she books next week's Bootcamp with it", () => they(BookTheBootcamp()));

Then('Marco, who leads it, finds Nina among those who come', () => actorCalled('Marco').attemptsTo(
  SignIn.to(workspace(FABIEN, `/agenda/${inDays(NEXT_BOOTCAMP.days)}/${NEXT_BOOTCAMP.id}`), personCalled('Marco'), Part('.agenda-session .session-facts', 'the session')),
  Wait.until(PartSaying('table.participants tr', personCalled('Nina').email), isPresent()),
  Show.the(PartSaying('table.participants tr', personCalled('Nina').email)),
));

const TheCard = () => PartSaying('table.list tr:has(td.num)', '10-session group card');
Then('Fabien finds Nina among his clients, with the card she paid', () => actorCalled('Fabien').attemptsTo(
  SignIn.to(backOffice(FABIEN, '/customers'), personCalled('Fabien'), Part('table.list', 'the clients')),
  Click.on(PageElement.located(By.css('a')).of(PartSaying('table.list tr', personCalled('Nina').email)).describedAs('Nina')),
  // among her passes: her purchases, below, have no count of sessions
  Wait.until(TheCard(), isPresent()),
  Ensure.that(Text.of(TheCard()), includes('/ 10')),
  Show.the(TheCard()),
));
Then('he finds her payment in his payments', () => they(
  Navigate.to(backOffice(FABIEN, '/payments')),
  Wait.until(Part('[data-payments] tbody tr', 'a payment'), isPresent()),
  Ensure.that(Text.of(Part('[data-payments] tbody tr:has(a)', 'the latest payment of a client')).replaceAll('\u00a0', ' '),
    and(includes('Nina Berger'), includes('10-session group card'), includes('CHF 220.00'), includes('Paid'))),
  Show.the(Part('[data-payments] tbody tr:has(a)', 'the latest payment of a client')),
));
