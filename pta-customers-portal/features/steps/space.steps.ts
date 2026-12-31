import { Given, Then, When } from '@cucumber/cucumber';
import { Ensure, equals, includes, isPresent, not } from '@serenity-js/assertions';
import { actorCalled, actorInTheSpotlight, type Activity, Question, Wait } from '@serenity-js/core';
import { By, Click, Enter, Navigate, PageElement, PageElements, Selected, Text, Value } from '@serenity-js/web';
import { accounts } from './setup.ts';
import { SignIn } from './signing-up.steps.ts';
import { Button, Link, ThePage, TheRefusal, TheTitle } from './site.ts';

const they = (...activities: Activity[]) => actorInTheSpotlight().attemptsTo(...activities);

// purchases
When(/^(\w+) looks at (?:his|her) purchases$/, (person: string) => actorCalled(person).attemptsTo(
  Navigate.to('/me/library'),
  Wait.until(PageElement.located(By.css('main article, main .notice')).describedAs('the purchases'), isPresent()),
));
const Pack = () => PageElement.located(By.css('article[data-pack]')).describedAs('the pack of exercises');
Then('he can open his video course', () => they(
  Wait.until(Text.of(PageElement.located(By.css('article[data-product]')).describedAs('the video course')), includes('Mobility at home, on video')),
  Ensure.that(PageElement.located(By.css('article[data-product] a[href="https://vimeo.com/76979871"]')).describedAs('the link to the video'), isPresent()),
));
Then('he reads the exercises of his pack', () => they(
  Wait.until(Pack(), isPresent()),
  Ensure.that(Text.of(Pack()), includes('Strength basics')),
  Ensure.that(Text.of(Pack()), includes('Romanian deadlift')),
  Ensure.that(Text.of(Pack()), includes('Farmer\'s carry')),
));
Then('she is led to the shop', () => they(
  Ensure.that(ThePage(), includes('Nothing to open yet.')),
  Ensure.that(PageElement.located(By.css('main .notice a[href="/shop"]')).describedAs('the link to the shop'), isPresent()),
));
Then('he is told that his packs of exercises are missing', () => they(
  Ensure.that(TheRefusal(), includes('Your exercise packs cannot be read for now.')),
  Ensure.that(Pack(), not(isPresent())),
));
Then('he is told that his videos and files are missing', () => they(
  Ensure.that(TheRefusal(), includes('Your videos and files cannot be read for now.')),
));

// training
/** Whether their coach has looked at it. */
const Review = () => PageElement.located(By.css('main p.state')).describedAs('whether it was reviewed');
const Field = (name: string) => PageElement.located(By.css(`form [name="${name}"]`)).describedAs(`the ${name}`);
const Send = () => Click.on(PageElement.located(By.css('main form button[type=submit]')).describedAs('the button to send'));
/** The no of every question; the yes comes first. */
const answerNo = Array.from({ length: 7 }, (_, i) =>
  Click.on(PageElement.located(By.css(`ol.screening li:nth-child(${i + 1}) label:nth-child(2)`)).describedAs(`no to question ${i + 1}`)));

const looksAtTheProfile = (person: string) => actorCalled(person).attemptsTo(
  Navigate.to('/me/training'),
  Wait.until(Field('sessionsPerWeek'), isPresent()),
);
Given(/^(\w+) is (?:filling in|looking at) (?:his|her) training profile$/, looksAtTheProfile);
When(/^(\w+) looks at her training profile$/, looksAtTheProfile);
When('he sends it', () => they(Send()));
When('he answers no to every health question, and sends it', () => they(...answerNo, Send()));
When('he gives his consent, and sends it', () => they(Click.on(Field('consent')), Send()));
When('she answers yes to a health question', () => they(
  Click.on(PageElement.located(By.css('ol.screening li:nth-child(2) label:nth-child(1)')).describedAs('yes to the second question')),
));
Then('she is advised to ask her doctor first', () => they(
  Wait.until(ThePage(), includes('please ask your doctor before training harder')),
));
Then('he reads that his coach will look at it', () => they(Wait.until(Text.of(Review()), includes('your coach will look at it'))));
When('she answers no to every health question, gives her consent, and wants to train {int} times a week', (times: number) => they(
  ...answerNo,
  Click.on(Field('consent')),
  Enter.theValue('A knee operation in 2024').into(Field('injuries')),
  Enter.theValue(String(times)).into(Field('sessionsPerWeek')),
  Send(),
));
Then('her answers are still there', () => they(
  Ensure.that(Value.of(Field('injuries')), equals('A knee operation in 2024')),
  Ensure.that(Value.of(Field('sessionsPerWeek')), equals('20')),
));
Then("she reads when her coach reviewed it, and nothing of the coach's notes", () => they(
  Ensure.that(Text.of(Review()), equals('Reviewed by your coach on 3 December 2026.')),
  Ensure.that(ThePage(), not(includes('Weak lower back'))),
));
Then('she reads that her sessions last {int} minutes', (minutes: number) => they(
  Ensure.that(Selected.optionIn(Field('minutesPerSession')), equals(`${minutes} minutes`)),
));
When('he erases it, and confirms', () => they(Click.on(Button('Erase my profile')), Click.on(Button('Yes, erase it'))));
Then('he finds an empty profile, which asks for his consent again', () => they(
  Wait.until(Field('consent'), isPresent()),
  Ensure.that(PageElement.located(By.css('main form input[name=goals]:checked')).describedAs('a goal'), not(isPresent())),
  Ensure.that(Button('Erase my profile'), not(isPresent())),
));
When(/^(\w+) looks at her programme$/, (person: string) => actorCalled(person).attemptsTo(
  Navigate.to('/me/programs'),
  Wait.until(PageElement.located(By.css('article.program')).describedAs('the programme'), isPresent()),
));
Then('she reads its sessions, with the sets, the load and the rest of each exercise', () => they(
  Ensure.that(ThePage(), includes('Strong back, 6 weeks')),
  Ensure.that(ThePage(), includes('A — legs and core')),
  Ensure.that(Text.of(PageElements.located(By.css('li.block')).describedAs('the exercises').first()), includes('Goblet squat')),
  Ensure.that(ThePage(), includes('3 × 10')),
  Ensure.that(ThePage(), includes('Load 12 kg')),
  Ensure.that(ThePage(), includes('rest 90 s')),
  Ensure.that(ThePage(), includes('3 × 30 s')),
));

// the language of the business's e-mails
When('she switches the site to German', () => they(
  Click.on(PageElement.located(By.css('header .langs button[lang=de]')).describedAs('Deutsch')),
));
Then('the business writes to her in German from now on', () => they(
  Wait.until(Question.about('the language the business was told', () => accounts.language ?? ''), equals('de')),
));

// closing the account
const Lost = (what: string) => Text.of(PageElement.located(By.css(`[data-lost=${what}]`)).describedAs(`what becomes of the ${what}`));
const CloseIt = () => Button('Yes, close my account');
const wantsToClose = (person: string) => actorCalled(person).attemptsTo(
  Navigate.to('/me/profile'),
  Wait.until(Link('Close my account'), isPresent()),
  Click.on(Link('Close my account')),
  Wait.until(PageElement.located(By.css('[data-lost], main [role=alert]')).describedAs('what it changes'), isPresent()),
);
When(/^(Alice) wants to close her account$/, wantsToClose);
When(/^(Alice) closes her account$/, async (person: string) => {
  await wantsToClose(person);
  await they(Click.on(CloseIt()));
});
Then('she reads which session is given back, and which is not', () => they(
  Ensure.that(Lost('sessions'), includes('Small group HIIT')),
  Ensure.that(Lost('sessions'), includes('Too late to cancel: not given back')),
  Ensure.that(Lost('sessions'), includes('Back on your pass')),
));
Then('she reads that her Unlimited pass cannot be used any more', () => they(
  Ensure.that(Lost('passes'), includes('can no longer be used')),
  Ensure.that(Lost('passes'), includes('Unlimited pass')),
));
Then('she reads that her training profile is erased, and until when her name is kept', () => they(
  Ensure.that(Lost('rest'), includes('with your health answers, is erased for good')),
  Ensure.that(Lost('rest'), includes('We keep your name and contact details until ')),
));
Then('she can still keep her account', () => they(
  Ensure.that(CloseIt(), isPresent()),
  Click.on(Link('Keep my account')),
  Navigate.to('/'),
  Wait.until(TheTitle(), equals('My space')),
));
Then('she cannot close it for now', () => they(
  Ensure.that(TheRefusal(), includes('cannot be read for now')),
  Ensure.that(CloseIt(), not(isPresent())),
));
Then('she reads that it is closed, in place of My space', () => they(
  Wait.until(TheTitle(), equals('Your account here is closed')),
  Ensure.that(Button('Open my account again'), isPresent()),
));
Then('she is offered to open it again, where she would buy a pass', () => they(
  Navigate.to('/shop'),
  Wait.until(Link('Open my account again'), isPresent()),
));
When('she opens it again', () => they(Navigate.to('/'), Wait.until(Button('Open my account again'), isPresent()), Click.on(Button('Open my account again'))));
Then('she finds My space again', () => they(Wait.until(TheTitle(), equals('My space'))));
Given("the business closed Emma's account", () => { /* in pta-customer's examples */ });
// in pta-customer's examples
Given('Emil closed his account three years ago', () => accounts.signOut('Emil'));
When(/^(Emil) signs in$/, (person: string) => actorCalled(person).attemptsTo(Navigate.to('/login'), SignIn.as(person)));
Then('he is welcomed as someone new, and nothing says that he had an account', () => they(
  Wait.until(TheTitle(), equals('Welcome, Emil')),
  Ensure.that(ThePage(), not(includes('closed'))),
));
When(/^(Emma) opens the site$/, (person: string) => actorCalled(person).attemptsTo(Navigate.to('/')));
Then('she reads that only the business can open it again', () => they(
  Wait.until(TheTitle(), equals('Your account here is closed')),
  Ensure.that(ThePage(), includes('can open it again. If you have a question, or want to come back, contact us.')),
  Ensure.that(Button('Open my account again'), not(isPresent())),
));
