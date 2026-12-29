import { Given, Then, When } from '@cucumber/cucumber';
import { Ensure, equals, includes, isPresent, not, startsWith } from '@serenity-js/assertions';
import { actorCalled, Task, Wait } from '@serenity-js/core';
import { By, Click, Enter, Navigate, PageElement, PageElements, Select, Text, Value } from '@serenity-js/web';
import { answered } from './setup.ts';
import { Button, CLIENTS, Link, Part, TheNotice, ThePage, TheRefusal, they, TheTitle } from './workspace.ts';

// profiles
const ToReview = (line: number) => Text.of(Part(`table.to-review tbody tr:nth-child(${line})`, `profile ${line} to review`));
When(/^(\w+) looks at the profiles to review$/, (person: string) => actorCalled(person).attemptsTo(
  Navigate.to('/profiles'),
  Wait.until(Part('table.to-review', 'the profiles to review'), isPresent()),
));
Then("he sees Hugo's, a doctor first, then Julien's", () => they(
  Ensure.that(ToReview(1), startsWith('Hugo Weber')),
  Ensure.that(ToReview(1), includes('Doctor first')),
  Ensure.that(ToReview(2), startsWith('Julien Favre')),
  Ensure.that(ToReview(2), not(includes('Doctor first'))),
));

const looksAtTheProfile = (person: string, client: string) => actorCalled(person).attemptsTo(
  Navigate.to(`/profiles/${CLIENTS[client]}`),
  Wait.until(TheTitle(), startsWith(client)),
);
Given(/^(\w+) is looking at (\w+)'s profile$/, looksAtTheProfile);
When(/^(\w+) looks at (\w+)'s profile$/, looksAtTheProfile);

const NotesForTheCoaches = () => Part('main form textarea[name=reviewNotes]', 'the notes for the coaches');
const MarkAsReviewed = () => Click.on(Part('main form button[type=submit]', 'the button to mark it reviewed'));
When("he adds that Julien's knee is to be taken care of, with a note for the coaches, and marks it reviewed", () => they(
  Click.on(PageElement.located(By.cssContainingText('main form fieldset.is-caution label', 'Knee')).describedAs('the knee')),
  Enter.theValue('Start with the box squat.').into(NotesForTheCoaches()),
  MarkAsReviewed(),
));
Then('he reads that his review is saved', () => they(Wait.until(TheNotice(), equals('Review saved.'))));
Then('the profile is marked as reviewed', () => they(
  Ensure.that(Text.of(Part('.page-head .badge', 'the state of the profile')), startsWith('Reviewed on')),
  Ensure.that(Value.of(NotesForTheCoaches()), equals('Start with the box squat.')),
));
When('he writes the note {string}, and marks it reviewed', (note: string) => they(Enter.theValue(note).into(NotesForTheCoaches()), MarkAsReviewed()));
Then('he is told that the profile changed, and that his review is not saved', () => they(
  Wait.until(TheRefusal(), includes('This profile changed while you were reading it, so your review was not saved.')),
));
When('he shows the new profile', () => they(Click.on(Button('Show the new profile')), Wait.until(Button('Show the new profile'), not(isPresent()))));
Then('he reads the new answers, and his note {string} is still there', (note: string) => they(
  Ensure.that(Text.of(Part('.profile-answers', 'the answers')), includes('Weight loss')),
  Ensure.that(Text.of(Part('.profile-answers', 'the answers')), includes('2 sessions a week, 30 minutes')),
  Ensure.that(Value.of(NotesForTheCoaches()), equals(note)),
));
Then('he is warned that he should see a doctor first, for his knee', () => they(
  Ensure.that(TheRefusal(), includes('the client should see a doctor before training harder')),
  Ensure.that(TheRefusal(), includes('Bone, joint or muscle problem')),
  Ensure.that(Text.of(Part('.profile-answers', 'the answers')), includes('My left knee hurts on the stairs.')),
));
Then('he reads that {int} exercise suits him, {int} is flagged for his knee, and {int} are above his level or need other equipment', (suitable: number, flagged: number, other: number) => they(
  Ensure.that(Text.of(Part('.fittings', 'how the library fits')), includes(`${suitable} suitable, ${flagged} flagged for their conditions, ${other} above their level or needing other equipment.`)),
  Ensure.that(Text.of(Part('.fittings .flagged li', 'the exercise flagged')), equals('Knee Goblet squat')),
));
Then('he reads that Bob has not filled it in yet', () => they(Ensure.that(ThePage(), includes('This client has not filled in their training profile yet.'))));
When("he opens Alice's profile from there", () => they(Click.on(Link('Alice Martin')), Wait.until(Part('.profile-answers', "Alice's answers"), isPresent())));

// their programmes
const Programmes = () => Part('.client-programs', 'their programmes');
Then('he finds her programme {string}, assigned', (title: string) => they(
  Wait.until(Programmes(), isPresent()),
  Wait.until(Text.of(Programmes()), includes(title)),
  Ensure.that(Text.of(Part('.client-programs li .badge', 'its state')), equals('Assigned')),
));
Then('he is told that her programmes cannot be read, not that she has none', () => they(
  Wait.until(Text.of(Programmes()), includes('cannot be read')),
  Ensure.that(Text.of(Programmes()), not(includes('No programme for this client yet'))),
));
const triesAgain = () => Click.on(Button('Try again'));
When(/^(?:(?:they|it) can be read|they answer|it answers) again, and he tries again$/, async () => {
  await answered();
  await they(triesAgain());
});
When('he starts a programme from the template {string}', (title: string) => they(
  Select.option(title).from(Part('.client-programs select[name=template]', 'the templates')),
));
Then('he is told, beside his programmes, that it failed', () => they(
  Wait.until(Text.of(Part('.client-programs [role=alert]', 'the refusal beside the programmes')), equals('Programmes are temporarily unavailable.')),
));

// the builder
const Draft = {
  title: () => Part('.program-builder input[name=title]', 'the title'),
  state: () => Text.of(Part('.page-head .badge', 'the state of the programme')),
  block: (css: string, what: string) => Part(`.program-builder .block ${css}`, what),
};
const StartAProgramme = {
  for: (client: string, title?: string) => Task.where(`#actor starts a programme for ${client}`,
    Navigate.to(`/programs/new?customer=${CLIENTS[client]}`),
    Wait.until(Draft.title(), isPresent()),
    ...(title ? [Enter.theValue(title).into(Draft.title())] : [])),
};
Given(/^(\w+) is starting a programme for (\w+), "([^"]+)"$/, (person: string, client: string, title: string) =>
  actorCalled(person).attemptsTo(StartAProgramme.for(client, title)));
When(/^(\w+) starts a programme for (\w+)$/, (person: string, client: string) => actorCalled(person).attemptsTo(StartAProgramme.for(client)));

const Choices = () => PageElements.located(By.css('.picker .choice')).describedAs('the exercises to choose from');
When('he looks for an exercise', () => they(Click.on(Button('Add an exercise')), Wait.until(Choices().count(), equals(6))));
Then('he finds the push-up first, and the goblet squat flagged for his knee', () => they(
  Ensure.that(Text.of(Choices().first()), equals('Push-up')),
  Ensure.that(Text.of(PageElement.located(By.cssContainingText('.picker .choice.is-flagged', 'Goblet squat')).describedAs('the goblet squat')), equals('Goblet squat\nKnee')),
));
When('he adds the push-up, in {int} sets of {int} with {int} seconds of rest, and assigns the programme', (sets: number, reps: number, rest: number) => they(
  Click.on(PageElement.located(By.cssContainingText('.picker .choice', 'Push-up')).describedAs('the push-up')),
  Enter.theValue(String(sets)).into(Draft.block('.block-fields > label:nth-of-type(1) input', 'the sets')),
  Enter.theValue(String(reps)).into(Draft.block('input[aria-label="Reps"]', 'the reps')),
  Enter.theValue(String(rest)).into(Draft.block('input[max="900"]', 'the rest')),
  Click.on(Button('Assign to the client')),
));
When('he assigns the programme', () => they(Click.on(Button('Assign to the client'))));
Then('he reads that the client sees it on the site', () => they(
  Wait.until(TheNotice(), includes('the client sees it')),
  Ensure.that(Draft.state(), equals('Assigned')),
));
Then('he is told that a programme to follow has exercises', () => they(Wait.until(TheRefusal(), equals('A programme to follow has exercises.'))));
Then('it is still a draft', () => they(Ensure.that(Draft.state(), equals('Draft'))));
Then('he is writing the draft {string} for Bob', (title: string) => they(
  Wait.until(Draft.title(), isPresent()),
  Ensure.that(Value.of(Draft.title()), equals(title)),
  Ensure.that(Draft.state(), equals('Draft')),
  Wait.until(ThePage(), includes('For Bob Keller')),
));
const Warning = () => Part('main [data-unchecked]', 'the warning');
Then('he is warned that the exercises are not checked against his profile', () => they(
  Wait.until(Warning(), isPresent()),
  Ensure.that(Text.of(Warning()), includes('cannot be read')),
  Ensure.that(Text.of(Warning()), includes('not checked')),
));
When('the profiles can be read again, and he tries again after writing the title {string}', async (title: string) => {
  await answered();
  await they(Enter.theValue(title).into(Draft.title()), triesAgain());
});
Then('he is not warned any more, and the title is still there', () => they(
  Wait.until(Warning(), not(isPresent())),
  Ensure.that(Value.of(Draft.title()), equals('Back in shape')),
));
Then('he is warned that Bob has no training profile', () => they(
  Wait.until(Warning(), isPresent()),
  Ensure.that(Text.of(Warning()), includes('has no training profile')),
));

Given("Marco is looking at Alice's programme", () => actorCalled('Marco').attemptsTo(
  Navigate.to('/programs/72000000-0000-0000-0000-000000000001'),
  Wait.until(Draft.title(), isPresent()),
));
When('he takes it back', () => they(Click.on(Button('Back to draft'))));
Then('it is a draft again', () => they(Wait.until(Draft.state(), equals('Draft'))));
When('he removes it, and confirms', () => they(Click.on(Button('Remove the programme')), Click.on(Button('Yes, remove it'))));
Then("he is back at Alice's profile", () => they(Wait.until(TheTitle(), equals('Alice Martin'))));
