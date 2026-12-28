import { Then, When } from '@cucumber/cucumber';
import { Ensure, equals, includes, isPresent, not } from '@serenity-js/assertions';
import { actorCalled, actorInTheSpotlight, type Activity, Task, Wait } from '@serenity-js/core';
import { By, Click, Enter, Navigate, PageElement, PageElements, Text } from '@serenity-js/web';
import { OnThePaymentPage } from './planning.ts';
import { Button, inDays, Notice, ThePage, TheTitle } from './site.ts';

const they = (...activities: Activity[]) => actorInTheSpotlight().attemptsTo(...activities);

/** pta-shopping's articles, by their names. */
const ARTICLES: Record<string, string> = {
  'Unlimited pass': '50000000-0000-0000-0000-000000000001',
  'Monthly group pass': '50000000-0000-0000-0000-000000000003',
  '10-session group card': '50000000-0000-0000-0000-000000000004',
  'Trial week': '50000000-0000-0000-0000-000000000005',
};
const item = (name: string) => `article[data-article="${ARTICLES[name]}"]`;
const Item = (name: string) => PageElement.located(By.css(item(name))).describedAs(`the ${name}`);
const InItem = (name: string, button: string) => PageElement.located(By.cssContainingText(`${item(name)} button`, button)).describedAs(`"${button}"`);
const shown = (isoDay: string) => new Intl.DateTimeFormat('en-GB', { day: 'numeric', month: 'short', year: 'numeric' }).format(new Date(isoDay));

const LookAt = {
  theShop: () => Task.where('#actor looks at the shop',
    Navigate.to('/shop'),
    Wait.until(Item('Unlimited pass'), isPresent())),
  mySpace: () => Task.where('#actor looks at My space',
    Navigate.to('/'),
    Wait.until(TheTitle(), equals('My space'))),
};
const Buy = (name: string, day: string) => Task.where(`#actor buys the ${name} from ${day}`,
  LookAt.theShop(),
  Click.on(InItem(name, 'Buy online')),
  Enter.theValue(day).into(PageElement.located(By.css(`${item(name)} input[type=date]`)).describedAs('the first day')),
  Click.on(InItem(name, 'Continue to secure payment')));

When(/^(\w+) looks at the shop$/, (person: string) => actorCalled(person).attemptsTo(LookAt.theShop()));
Then('the first thing he sees is the Trial week', () => they(
  Wait.until(Item('Trial week'), isPresent()),
  Ensure.that(Text.of(PageElements.located(By.css('article.item h3')).describedAs('the articles').first()), equals('Trial week')),
));
Then('she is not offered the Trial week', () => they(
  // once it is known who she is: what she holds is told
  Wait.until(Text.of(Item('Unlimited pass')), includes('You have it')),
  Ensure.that(Item('Trial week'), not(isPresent())),
));
Then('she reads until when she has the Unlimited pass, and cannot buy it', () => they(
  Wait.until(Text.of(Item('Unlimited pass')), includes(`You have it until ${shown(inDays(335))}`)),
  Ensure.that(InItem('Unlimited pass', 'Buy online'), not(isPresent())),
));
Then('she can buy the 10-session group card again', () => they(
  // what she holds has been read: the others can be bought
  Wait.until(InItem('Unlimited pass', 'Buy online'), isPresent()),
  Ensure.that(InItem('10-session group card', 'Buy online'), isPresent()),
));

When(/^(Bob) buys the (.+) from next week, and (pays|leaves without paying)$/, (person: string, name: string, then: string) =>
  actorCalled(person).attemptsTo(
    Buy(name, inDays(7)),
    then === 'pays' ? OnThePaymentPage.pay() : OnThePaymentPage.leave(),
  ));
Then('he is thanked, and reads that it starts next week', () => they(
  Wait.until(TheTitle(), equals("Thank you, it's paid")),
  Ensure.that(ThePage(), includes(`Your 10-session group card starts on ${shown(inDays(7))}. You paid CHF 220.00`)),
));
Then('he is told that nothing was charged', () => they(Ensure.that(Text.of(Notice()), includes('Nothing was charged.'))));
Then('he is told that his payment is refunded', () => they(
  Wait.until(TheTitle(), equals('Payment refunded')),
  Ensure.that(ThePage(), includes('this payment is refunded in full')),
));

const Request = () => PageElement.located(By.css('li.request')).describedAs('the request');
When(/^(Bob) asks for the (.+)$/, (person: string, name: string) => actorCalled(person).attemptsTo(
  LookAt.theShop(),
  Click.on(InItem(name, 'Request it instead')),
  Wait.until(Text.of(Item(name)), includes('Requested · awaiting confirmation')),
));
Then('he sees it waiting in My space', () => they(
  LookAt.mySpace(),
  Wait.until(Request(), isPresent()),
  Ensure.that(Text.of(Request()), includes('Monthly group pass')),
  Ensure.that(Text.of(Request()), includes('awaiting confirmation by the agency')),
));
When('he cancels his request', () => they(Click.on(Button('Cancel request'))));
Then('it is no longer waiting in My space', () => they(Wait.until(Request(), not(isPresent()))));

When(/^(\w+) looks at My space$/, (person: string) => actorCalled(person).attemptsTo(LookAt.mySpace()));
const Pass = () => PageElement.located(By.css('li.subscription')).describedAs('her pass');
Then('she reads that her 10-session group card is used up, and can buy another one', () => they(
  Wait.until(Pass(), isPresent()),
  Ensure.that(Text.of(Pass()), includes('10-session group card')),
  Ensure.that(Text.of(Pass()), includes('Used up')),
  Ensure.that(PageElement.located(By.css('li.subscription a[href="/shop"]')).describedAs('the link to the shop'), isPresent()),
));
Then('she sees her next bookings and her Unlimited pass', () => they(
  Wait.until(PageElement.located(By.css('li.booking')), isPresent()),
  Wait.until(Pass(), isPresent()),
  Ensure.that(Text.of(Pass()), includes('Unlimited pass')),
));
