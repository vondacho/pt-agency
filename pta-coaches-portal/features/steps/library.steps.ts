import { Before, Given, Then, When } from '@cucumber/cucumber';
import { Ensure, equals, includes, isPresent, not } from '@serenity-js/assertions';
import { actorCalled, type Actor, Interaction, Task, Wait } from '@serenity-js/core';
import type { PlaywrightPage } from '@serenity-js/playwright';
import { Attribute, By, Click, Enter, Navigate, Page, PageElement, PageElements, Select, Text, Value } from '@serenity-js/web';
import { meanwhile, theLibraryChanges } from './setup.ts';
import { Button, Link, Part, Refusal, TheNotice, ThePage, TheRefusal, they, TheTitle } from './workspace.ts';

Before(() => theLibraryChanges());

const LUCIAS = '70000000-0000-0000-0000-0000000000';
const Exercises = () => PageElements.located(By.css('.exercise-card')).describedAs('the exercises shown');
const Exercise = (name: string) => PageElement.located(By.cssContainingText('.exercise-card', name)).describedAs(`the exercise "${name}"`);
const Opening = (name: string) => PageElement.located(By.cssContainingText('.exercise-card .exercise-open', name)).describedAs(`"${name}", to open it`);
const On = (name: string, button: string) => PageElement.located(By.cssContainingText('button', button)).of(Exercise(name)).describedAs(`"${button}" of "${name}"`);

// searching
const LookAtTheLibrary = () => Task.where('#actor looks at the library',
  Navigate.to('/library'),
  Wait.until(Exercises().count(), equals(6)));
const looks = (person: string) => actorCalled(person).attemptsTo(LookAtTheLibrary());
const SearchFor = (words: string) => Enter.theValue(words).into(Part('.library-search input[name=q]', 'the search'));

Given(/^(\w+) is looking at the library$/, looks);
When(/^(\w+) looks for the exercises needing only a mat$/, (person: string) => actorCalled(person).attemptsTo(
  LookAtTheLibrary(),
  Click.on(PageElement.located(By.cssContainingText('.library-search fieldset label', 'Mat')).describedAs('the mat')),
));
Then('he sees the plank alone', () => they(
  Wait.until(Exercises().count(), equals(1)),
  Ensure.that(Exercise('Plank'), isPresent()),
));
When('he clears his search', () => they(Click.on(Button('Clear the filters'))));
Then('he sees the whole library', () => they(Wait.until(Exercises().count(), equals(6))));
When(/^(\w+) searches the library for "([^"]+)"$/, (person: string, words: string) => actorCalled(person).attemptsTo(LookAtTheLibrary(), SearchFor(words)));
When('he searches it for {string}', (words: string) => they(SearchFor(words)));
Then('he is told that no exercise matches, not that the library is empty', () => they(
  Wait.until(Part('p.empty', 'that there is none'), isPresent()),
  Ensure.that(Text.of(Part('p.empty', 'that there is none')), equals('No exercise matches.')),
  Ensure.that(Refusal(), not(isPresent())),
));
Then('he is told that it is temporarily unavailable, and his search is still there', () => they(
  Wait.until(TheRefusal(), includes('temporarily unavailable')),
  Ensure.that(Value.of(Part('.library-search input[name=q]', 'the search')), equals('zumba')),
));

// writing
const Name = () => Part('.exercise-editor input[name=name]', 'the name');
const Description = () => Part('.exercise-editor textarea[name=description]', 'the description');
const Language = (code: string) => PageElement.located(By.cssContainingText('.exercise-editor button.lang', code)).describedAs(`the texts in ${code}`);
const Save = () => Click.on(Part('.exercise-editor button[type=submit]', 'the button to save it'));
const StartWriting = () => Task.where('#actor starts writing an exercise',
  Click.on(Button('New exercise')),
  Wait.until(Name(), isPresent()));
const NameAndSave = (english: string, french: string) => Task.where(`#actor names the exercise "${english}" and saves it`,
  Enter.theValue(english).into(Name()),
  Click.on(Language('FR')),
  Enter.theValue(french).into(Name()),
  Save());

Given(/^(\w+) is writing a new exercise$/, (person: string) => actorCalled(person).attemptsTo(LookAtTheLibrary(), StartWriting()));
When('he names it {string}, and {string} in French, and saves it', (english: string, french: string) => they(NameAndSave(english, french)));
Then('he reads that it is saved, in both languages', () => they(
  Wait.until(TheNotice(), equals('Saved.')),
  Ensure.that(Text.of(Language('EN')), includes('✓')),
  Ensure.that(Text.of(Language('FR')), includes('✓')),
  Ensure.that(Refusal(), not(isPresent())),
));
Then('the wall sit is in the library', () => they(Click.on(Button('Back to the library')), Wait.until(Exercise('Wall sit'), isPresent())));
When('he describes it without a name, and saves it', () => they(Enter.theValue('Back against the wall.').into(Description()), Save()));
Then('he is told to give it a name, and what he wrote is still there', () => they(
  Wait.until(TheRefusal(), equals('Give the exercise a name.')),
  Ensure.that(Value.of(Description()), equals('Back against the wall.')),
));

Given(/^(\w+) wrote the wall sit$/, (person: string) => actorCalled(person).attemptsTo(
  LookAtTheLibrary(), StartWriting(), NameAndSave('Wall sit', 'La chaise'),
  Wait.until(TheNotice(), equals('Saved.')),
));
/** The kind the browser gives a file goes by its name. */
const Choose = (name: string, mimeType: string) => Interaction.where(`#actor chooses the file ${name}`, async (actor) => {
  const page = await (await (actor as Actor).answer(Page.current()) as PlaywrightPage).nativePage();
  await page.locator('.exercise-editor input[type=file]').setInputFiles({ name, mimeType, buffer: Buffer.from('RIFF0000WEBPVP8 wall sit') });
});
const Pictures = () => PageElements.located(By.css('.picture-list li')).describedAs('its pictures');
/** The wall sit has one already in the library's example, none when it has just been written. */
When('he adds a picture of it', () => they(Choose('wall-sit.webp', 'image/webp')));
Then('it has a picture', () => they(Wait.until(Pictures().count(), equals(1))));
When('he adds a text file instead of a picture', () => they(Choose('wall-sit.txt', 'text/plain')));
Then('he is told which pictures are accepted, and it still has one', () => they(
  Wait.until(TheRefusal(), equals('A picture is a JPEG, PNG or WebP image.')),
  Ensure.that(Pictures().count(), equals(1)),
));
When('he removes the picture', () => they(Click.on(PageElement.located(By.css('.picture-list li button')).describedAs('the button to remove it'))));
Then('it has no picture any more', () => they(Wait.until(Pictures().count(), equals(0)), Ensure.that(Refusal(), not(isPresent()))));

When('he wants to remove it', () => they(Click.on(Button('Remove the exercise'))));
Then('he is asked to confirm', () => they(Wait.until(Text.of(Part('.exercise-editor .actions [role=alert]', 'the question')), equals('Remove this exercise and its pictures for good?'))));
When('he confirms', () => they(Click.on(Button('Yes, remove it'))));
Then(/^the (wall sit|salsa step) is not in the library any more$/, (name: string) => they(
  Wait.until(Exercises().count(), equals(6)),
  Ensure.that(Exercise(name === 'wall sit' ? 'Wall sit' : 'Salsa basic step'), not(isPresent())),
));
Given(/^(\w+) is changing the exercise "([^"]+)"$/, (person: string, name: string) => actorCalled(person).attemptsTo(
  LookAtTheLibrary(), Click.on(Opening(name)), Wait.until(Name(), isPresent()),
));
When('he makes it private', () => they(Select.option('Private').from(Part('.exercise-editor select[name=visibility]', 'who may use it')), Save()));
Then('he is told that a pack on offer holds it', () => they(Wait.until(TheRefusal(), includes('A pack on offer holds this exercise'))));

// another business's
const SALSA = 'Salsa basic step';
Given(/^(\w+) uses Lucia's salsa step$/, async (person: string) => {
  await meanwhile('Training API', 'POST', `/marketplace/${LUCIAS}11/use`);
  await actorCalled(person).attemptsTo(Navigate.to('/library'), Wait.until(Exercise(SALSA), isPresent()));
});
When('he opens it from his library', () => they(Click.on(Opening(SALSA))));
When('he opens the salsa step', () => they(Click.on(Opening(SALSA))));
const Reading = (css: string, what: string) => Part(`.exercise-reading ${css}`, what);
Then('he reads its steps, its video and its two pictures', () => they(
  Wait.until(Part('.exercise-reading', 'the exercise in full'), isPresent()),
  Ensure.that(Text.of(Part('.exercise-reading', 'the exercise in full')), includes('The salsa basic, forward and back, to the beat.')),
  Ensure.that(PageElements.located(By.css('.exercise-reading ol li')).describedAs('its steps').count(), equals(3)),
  Ensure.that(Text.of(Reading('ol li:first-child', 'the first step')), equals('Step forward with the left foot on 1')),
  Ensure.that(Attribute.called('href').of(Reading('a[data-video]', 'its video')), equals('https://vimeo.com/76979871')),
  Ensure.that(PageElements.located(By.css('.exercise-reading img')).describedAs('its pictures').count(), equals(2)),
));
Then('he can change nothing', () => they(
  Ensure.that(Part('main input, main textarea, main select', 'a field'), not(isPresent())),
  Ensure.that(Button('Save'), not(isPresent())),
  Ensure.that(Button('Remove'), not(isPresent())),
));
When('he stops using it', () => they(Click.on(On(SALSA, 'Stop using it'))));
Given("Fabien bought Lucia's pack, with the reggaeton squat jump", () =>
  meanwhile('Training API', 'POST', '/licences', { pack: '73000000-0000-0000-0000-000000000011', order: '0d000000-0000-0000-0000-000000000003' }));
When(/^(\w+) looks at the library$/, (person: string) => actorCalled(person).attemptsTo(Navigate.to('/library'), Wait.until(Exercise('Push-up'), isPresent())));
Then('the reggaeton squat jump is there, bought, and he cannot stop using it', () => they(
  Ensure.that(Text.of(Exercise('Reggaeton squat jump')), includes('Bought')),
  Ensure.that(On('Reggaeton squat jump', 'Stop using it'), not(isPresent())),
));

// the marketplace
const openTheMarketplace = (person: string) => actorCalled(person).attemptsTo(Navigate.to('/marketplace'), Wait.until(TheTitle(), equals('Marketplace')));
When(/^(\w+) opens the marketplace$/, openTheMarketplace);
Given(/^(\w+) is looking at the marketplace$/, async (person: string) => {
  await openTheMarketplace(person);
  await they(Wait.until(Exercises().count(), equals(2)));
});
When('he chooses to use the salsa step as it is', () => they(Click.on(On(SALSA, 'Use it as it is'))));
Then('he reads that it is in his library', () => they(
  Wait.until(TheNotice(), equals('Salsa basic step is in your library.')),
  Wait.until(Text.of(Exercise(SALSA)), includes('In your library')),
));
const BackToTheLibrary = () => Task.where('#actor goes back to the library', Click.on(Link('Library')), Wait.until(Exercise('Push-up'), isPresent()));
Then('the library has the salsa step, from Lucia', () => they(
  BackToTheLibrary(),
  Ensure.that(Text.of(Exercise(SALSA)), includes('From Lucia Núñez')),
));
When('he copies the salsa step', () => they(Click.on(On(SALSA, 'Copy to my library'))));
Then('he reads that the copy is his to change', () => they(
  Wait.until(TheNotice(), equals('Salsa basic step is copied into your library: it is yours to change.')),
));
Then('the library has the salsa step, private, copied from Lucia', () => they(
  BackToTheLibrary(),
  Ensure.that(Text.of(Exercise(SALSA)), includes('Private')),
  Ensure.that(Text.of(Exercise(SALSA)), includes('Copied from Lucia Núñez’s library.')),
));
When('he chooses to use the cumbia, which Lucia has just withdrawn', () => they(Click.on(On('Cumbia march', 'Use it as it is'))));
Then('he is told {string}, and it is not offered any more', (said: string) => they(
  Wait.until(TheRefusal(), equals(said)),
  Wait.until(Exercises().count(), equals(1)),
  Ensure.that(Exercise('Cumbia march'), not(isPresent())),
));
Then('he is told that the marketplace is temporarily unavailable, and nothing is loading', () => they(
  Wait.until(TheRefusal(), includes('The marketplace is temporarily unavailable.')),
  Ensure.that(ThePage(), not(includes('Loading'))),
));
Then('he sees what Lucia shares, and is told nothing more', () => they(
  Wait.until(Exercises().count(), equals(2)),
  Ensure.that(Refusal(), not(isPresent())),
));
