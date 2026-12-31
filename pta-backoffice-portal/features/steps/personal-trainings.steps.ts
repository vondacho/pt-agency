import { After, Given, Then, When } from '@cucumber/cucumber';
import { Ensure, equals, includes, isPresent, not } from '@serenity-js/assertions';
import { actorCalled, actorInTheSpotlight, Task, Wait } from '@serenity-js/core';
import { By, Click, Enter, PageElement, PageElements, Select, Text } from '@serenity-js/web';
import { LookAtThePlanning, TheDialog, TheSessionsPlanned, TheNotice, tell, whatWasSaid } from './planning.ts';
import { namesCanBeRead } from './setup.ts';

/** The row of the planning which says so. */
const Row = (words: string) => PageElement.located(By.cssContainingText('table.list tbody tr', words)).describedAs(`the line of ${words}`);
const ThePlanning = () => Text.of(PageElement.located(By.css('pta-sessions-list table.list')).describedAs('the planning'));
const Show = (what: string) => Click.on(PageElement.located(By.cssContainingText('[data-group=show] a', what)).describedAs(`"${what}"`));
const ShownIs = (what: string) => Wait.until(Text.of(PageElement.located(By.css('[data-group=show] [aria-current=true]')).describedAs('what is shown')), equals(what));
const ThePage = () => Text.of(PageElement.located(By.css('main')).describedAs('the page'));
const Fields = () => PageElements.located(By.css('form.panel [formcontrolname]')).describedAs('what can be changed');
const TRAINING = 'Personal training';

When(/^(Dana) looks at next week's planning$/, (person: string) => actorCalled(person).attemptsTo(LookAtThePlanning.ofTheWeek(1), Wait.until(Row(TRAINING), isPresent())));
Given(/^(Dana) is looking at next week's planning$/, (person: string) => actorCalled(person).attemptsTo(LookAtThePlanning.ofTheWeek(1), Wait.until(Row(TRAINING), isPresent())));

Then('she reads the personal trainings of Nora, at home, and of Alice, at the gym, beside the Small group HIIT', () => actorInTheSpotlight().attemptsTo(
  Ensure.that(Text.of(Row('Nora Fischer')), includes(TRAINING)),
  Ensure.that(Text.of(Row('Nora Fischer')), includes('At home')),
  Ensure.that(Text.of(Row('Nora Fischer')), includes('To assign')),
  Ensure.that(Text.of(Row('Alice Martin')), includes('Operhythm studio')),
  Ensure.that(Text.of(Row('Alice Martin')), includes('Marco Rossi')),
  Ensure.that(Row('Small group HIIT'), isPresent()),
));
Then('where Nora lives is not in the planning', () => actorInTheSpotlight().attemptsTo(Ensure.that(ThePlanning(), not(includes('Rue du Lac')))));

When('she shows the personal trainings only', () => actorInTheSpotlight().attemptsTo(Show('Personal trainings'), ShownIs('Personal trainings')));
When('she shows the classes only', () => actorInTheSpotlight().attemptsTo(Show('Classes'), ShownIs('Classes')));
Then('she reads three personal trainings, and no class', () => actorInTheSpotlight().attemptsTo(Ensure.that(TheSessionsPlanned(), equals([TRAINING, TRAINING, TRAINING]))));
Then('she reads the Small group HIIT, and no personal training', () => actorInTheSpotlight().attemptsTo(Ensure.that(TheSessionsPlanned(), equals(['Small group HIIT']))));

Given("the clients' names cannot be read", () => namesCanBeRead(false));
After('@appointments', () => namesCanBeRead(true));
Then('she reads three personal trainings, without a name', () => actorInTheSpotlight().attemptsTo(
  Ensure.that(ThePlanning(), not(includes('Nora'))),
  Ensure.that(TheSessionsPlanned(), equals([TRAINING, TRAINING, TRAINING, 'Small group HIIT'])),
));

// --- another coach

Given("Nora's personal training has nobody to lead it any more", () => actorCalled('Dana').attemptsTo(
  LookAtThePlanning.ofTheWeek(1),
  Wait.until(Row('Nora Fischer'), isPresent()),
  Ensure.that(Text.of(Row('Nora Fischer')), includes('To assign')),
));
When('Dana gives it to Marco, with the word {string}', (word: string) => actorCalled('Dana').attemptsTo(
  Task.where('#actor gives it to Marco',
    Wait.until(PageElement.located(By.cssContainingText('td.assign option', 'Marco Rossi')).describedAs('Marco among the instructors'), isPresent()),
    Select.option('Marco Rossi').from(PageElement.located(By.css('td.assign select')).describedAs('the instructors')),
    Click.on(PageElement.located(By.css('td.assign .row-actions button')).describedAs('"Assign"')),
    tell('Assign', word)),
));
Then('she was told that Nora hears of it by e-mail', () => actorInTheSpotlight().attemptsTo(
  Ensure.that(whatWasSaid(), includes('Nora Fischer is told by e-mail that Marco Rossi leads it now'))));
Then('Marco leads it', () => actorInTheSpotlight().attemptsTo(
  Wait.until(TheNotice(), includes('Marco Rossi leads Personal training')),
  // until then, Marco is among the instructors to choose from
  Wait.until(Text.of(Row('Nora Fischer')), not(includes('To assign'))),
  Ensure.that(Text.of(Row('Nora Fischer')), includes('Marco Rossi')),
));
Then('nobody leads it yet', () => actorInTheSpotlight().attemptsTo(
  LookAtThePlanning.ofTheWeek(1),
  Wait.until(Row('Nora Fischer'), isPresent()),
  Ensure.that(Text.of(Row('Nora Fischer')), includes('To assign')),
));

// --- its page

const Open = (words: string) => Task.where(`#actor opens the training of ${words}`,
  Click.on(PageElement.located(By.css('td:nth-child(3) a')).of(Row(words)).describedAs(`the training of ${words}`)),
  Wait.until(PageElement.located(By.css('dl.facts')).describedAs('what was booked'), isPresent()));
Given("Dana is looking at Nora's personal training", () => actorCalled('Dana').attemptsTo(
  LookAtThePlanning.ofTheWeek(1), Wait.until(Row('Nora Fischer'), isPresent()), Open('Nora Fischer')));
Then('she reads where Nora lives, and can only change when, with whom and the note', () => actorInTheSpotlight().attemptsTo(
  Ensure.that(ThePage(), includes('Rue du Lac 3, 1003')),
  Ensure.that(Fields().count(), equals(5)),
  ...['day', 'start', 'stop', 'instructorId', 'note'].map((field) => Ensure.that(PageElement.located(By.css(`[formcontrolname=${field}]`)).describedAs(field), isPresent())),
));
When('she moves it to 11:00, with the word {string}', (word: string) => actorInTheSpotlight().attemptsTo(
  Enter.theValue('11:00').into(PageElement.located(By.css('[formcontrolname=start]')).describedAs('the start')),
  Enter.theValue('12:00').into(PageElement.located(By.css('[formcontrolname=stop]')).describedAs('the end')),
  Click.on(PageElement.located(By.css('form.panel button[type=submit]')).describedAs('"Save"')),
  tell('Save', word)));

Then('she reads that one is being paid', () => actorInTheSpotlight().attemptsTo(Ensure.that(ThePlanning(), includes('Being paid, until'))));
When('she opens it', () => actorInTheSpotlight().attemptsTo(Open('Being paid')));
Then('she reads that it is being paid, and can neither change nor cancel it', () => actorInTheSpotlight().attemptsTo(
  Ensure.that(ThePage(), includes('The client is paying for it')),
  Ensure.that(Fields().count(), equals(0)),
  Ensure.that(PageElement.located(By.css('form.panel button')).describedAs('a button to change it'), not(isPresent())),
  Ensure.that(TheDialog(), not(isPresent())),
));
