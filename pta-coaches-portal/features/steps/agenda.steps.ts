import { type DataTable, Given, Then, When } from '@cucumber/cucumber';
import { contain, Ensure, equals, includes, isPresent, not } from '@serenity-js/assertions';
import { actorCalled, Duration, Task, Wait } from '@serenity-js/core';
import { Attribute, By, Click, Enter, Navigate, PageElement, PageElements, Select, Text } from '@serenity-js/web';
import { opensTheWorkspaceOf } from './setup.ts';
import { Button, inDays, Part, TheNotice, ThePage, TheRefusal, they, TheTitle } from './workspace.ts';

/** The sessions of pta-booking's examples that coaches open, and the day they take place. */
const SESSIONS = {
  "yesterday's Small group HIIT": [-1, 'ec000000-0000-0000-0000-000000000011'],
  "tomorrow's Mobility & stretching": [1, 'ec000000-0000-0000-0000-000000000012'],
  "tomorrow's online training": [1, 'ec000000-0000-0000-0000-000000000013'],
  'the Bootcamp of the day after tomorrow': [2, 'ec000000-0000-0000-0000-000000000014'],
  'a session that Léa leads': [0, 'ec000000-0000-0000-0000-000000000015'],
} as const;

const Rows = () => PageElements.located(By.css('table.sessions tbody tr')).describedAs('the sessions');
const cell = (row: number, css: string) => Text.of(Part(`table.sessions tbody tr:nth-child(${row}) ${css}`, `the ${css} of session ${row}`));

const View = (view: 'day' | 'week' | 'month') => Part(`.views button:nth-child(${['day', 'week', 'month'].indexOf(view) + 1})`, `the ${view}`);

const lookAtTheAgenda = () => Task.where('#actor looks at their agenda',
  Navigate.to('/agenda'),
  Wait.until(Part('main table.sessions', 'the sessions'), isPresent()));

// the day
Given(/^(\w+) is looking at his agenda$/, (person: string) => actorCalled(person).attemptsTo(lookAtTheAgenda()));
When(/^(\S+) looks at (?:his|her) agenda$/, (person: string) => actorCalled(person).attemptsTo(lookAtTheAgenda()));
When(/^(\w+) opens his agenda$/, (person: string) => actorCalled(person).attemptsTo(Navigate.to('/agenda')));
When(/^(\w+) looks at a day when he leads nothing$/, (person: string) => actorCalled(person).attemptsTo(Navigate.to(`/agenda?date=${inDays(9)}`)));

Then("he sees tonight's sessions in their order:", (table: DataTable) => they(
  Ensure.that(Rows().count(), equals(table.hashes().length)),
  ...table.hashes().flatMap(({ time, session, place, seats }, i) => [
    Ensure.that(cell(i + 1, 'td.when'), equals(time)),
    Ensure.that(cell(i + 1, 'td a'), equals(session)),
    Ensure.that(cell(i + 1, 'td:nth-child(3)'), equals(place)),
    Ensure.that(cell(i + 1, 'td.num'), equals(seats)),
  ]),
));
Then('he sees {int} sessions', (count: number) => they(Wait.until(Rows().count(), equals(count))));
When('he looks at the month, and opens today', () => they(
  Click.on(View('month')),
  Click.on(Part('button.month-day.is-today.has-sessions', 'today')),
));
When('he looks at the week', () => they(Click.on(View('week'))));
When('he leaves the agenda, and comes back to it', () => they(Navigate.to('/profiles'), Navigate.to('/agenda')));
Then('he still sees the week', () => they(
  Wait.until(Button('This week'), isPresent()),
  Ensure.that(Attribute.called('aria-pressed').of(View('week')), equals('true')),
));
Then('he reads that there is no session this day', () => they(Wait.until(ThePage(), includes('No session this day.'))));
Then('she sees {string} of Fabien Gérard, then {string} of Lucia Núñez', (first: string, second: string) => they(
  Ensure.that(Rows().count(), equals(2)),
  ...[[first, 'Fabien Gérard'], [second, 'Lucia Núñez']].flatMap(([session, business], i) => [
    Ensure.that(cell(i + 1, 'td a'), equals(session)),
    Ensure.that(cell(i + 1, 'td:nth-child(3)'), equals(business)),
  ]),
));
Then("she sees {string} only, and nothing of Lucia Núñez's business", (session: string) => they(
  Ensure.that(Rows().count(), equals(1)),
  Ensure.that(cell(1, 'td a'), equals(session)),
  Ensure.that(ThePage(), not(includes('Lucia'))),
));
Then('he is told that his agenda is unavailable, not that he has no session', () => they(
  Wait.until(TheRefusal(), equals('Your agenda is temporarily unavailable.')),
  Ensure.that(ThePage(), not(includes('No session'))),
));

// who comes
const opens = (person: string, session: string) => {
  const [day, id] = SESSIONS[session as keyof typeof SESSIONS];
  return actorCalled(person).attemptsTo(
    Navigate.to(`/agenda/${inDays(day)}/${id}`),
    Wait.until(Part('.agenda-session .session-facts, .agenda-session .empty', 'the session'), isPresent()),
  );
};
Given(new RegExp(`^(\\w+) has opened (${Object.keys(SESSIONS).join('|')})$`), opens);
When(new RegExp(`^(\\w+) opens (${Object.keys(SESSIONS).join('|')})$`), opens);

const Participant = (name: string) => PageElement.located(By.cssContainingText('table.participants tbody tr', name)).describedAs(name);
const Participants = () => PageElements.located(By.css('table.participants tbody tr')).describedAs('the participants');
const Of = (name: string, css: string, what: string) => PageElement.located(By.css(css)).of(Participant(name)).describedAs(`${what} of ${name}`);
const Answer = (name: string, answer: 'Came' | 'No-show') => Of(name, `.attendance button:nth-child(${answer === 'Came' ? 1 : 2})`, `"${answer}"`);

Then('he reads who comes:', (table: DataTable) => they(
  Ensure.that(Participants().count(), equals(table.hashes().length)),
  ...table.hashes().flatMap(({ client, booking }, i) => [
    Ensure.that(Text.of(Part(`table.participants tbody tr:nth-child(${i + 1}) td:nth-child(1)`, `participant ${i + 1}`)), equals(client)),
    Ensure.that(Text.of(Part(`table.participants tbody tr:nth-child(${i + 1}) td:nth-child(2)`, `the booking of participant ${i + 1}`)), equals(booking)),
  ]),
));
Then("he can call Alice, write to her, and reads the business's note about her", () => they(
  Ensure.that(Of('Alice', 'a[href="tel:+41 79 123 45 67"]', 'the phone'), isPresent()),
  Ensure.that(Of('Alice', 'a[href="mailto:alice@example.ch"]', 'the e-mail'), isPresent()),
  Ensure.that(Text.of(Of('Alice', '.notes', 'the note')), equals('Weak lower back: core work before any lifting.')),
));
Then('he cannot tell yet who came', () => they(Ensure.that(Part('.attendance', 'who came'), not(isPresent()))));
Then("he reads that Hugo's pass is to be confirmed, and that the minimum of {int} is not reached", (minimum: number) => they(
  Ensure.that(Text.of(Of('Hugo', 'td .badge', 'the booking')), equals('Pass, to confirm')),
  Ensure.that(ThePage(), includes(`Minimum ${minimum} not reached`)),
));
Then('he reads the address and how to get in', () => they(
  Ensure.that(Text.of(Part('address.venue', 'the venue')), includes('Rue du Lac 12, 1003 Lausanne')),
  Ensure.that(Text.of(Part('address.venue', 'the venue')), includes('Ground floor, entrance on the courtyard.')),
));
Then('he can show the venue on the map', () => they(
  // nothing is asked of the map server before
  Ensure.that(Part('pta-venue-map', 'the map'), not(isPresent())),
  Click.on(Button('Show the map')),
  Wait.until(Part('.pta-map-pin[title="Operhythm studio"]', 'the venue on the map'), isPresent()),
  Wait.until(Part('img.leaflet-tile-loaded', "the map's picture"), isPresent()),
  Click.on(Button('Hide the map')),
  Wait.until(Part('pta-venue-map', 'the map'), not(isPresent())),
));
Then('the {int} participants are still there, without their names', (count: number) => they(
  Ensure.that(Participants().count(), equals(count)),
  Ensure.that(Text.of(Participants().first()), includes('Unknown participant')),
  Ensure.that(ThePage(), not(includes('Alice'))),
));
Then('he reads that this session is not in his agenda', () => they(Ensure.that(ThePage(), includes('This session is not in your agenda.'))));

// who came
const Summary = () => Text.of(Part('.attendance-summary', 'how many came'));
const tellsThat = (name: string, answer: 'Came' | 'No-show') => Click.on(Answer(name, answer));
const isTold = (name: string, answer: 'Came' | 'No-show') => Wait.until(Attribute.called('aria-pressed').of(Answer(name, answer)), equals('true'));

Then('nobody was told yet to have come', () => they(Ensure.that(Summary(), equals('0 came · 0 no-show · 2 to tell'))));
When('he tells that Alice came, and that Bob did not', () => they(
  tellsThat('Alice', 'Came'), isTold('Alice', 'Came'), tellsThat('Bob', 'No-show'), isTold('Bob', 'No-show'),
));
When('he tells that Alice came', () => they(tellsThat('Alice', 'Came'), isTold('Alice', 'Came')));
When('he presses the same answer again', () => they(tellsThat('Alice', 'Came')));
When('he tells that Alice did not come', () => they(tellsThat('Alice', 'No-show')));
Then('he reads {string}', (summary: string) => they(Wait.until(Summary(), equals(summary))));
Then('he is told that it was not recorded', () => they(Wait.until(TheRefusal(), equals('Your agenda is temporarily unavailable.'))));
Then('Alice is still told to have come', () => they(isTold('Alice', 'Came'), Ensure.that(Summary(), equals('1 came · 0 no-show · 1 to tell'))));
Then('he is not asked whether Carla came, who had no seat', () => they(
  Ensure.that(Participant('Carla'), isPresent()),
  Ensure.that(Of('Carla', '.attendance button', 'an answer'), not(isPresent())),
));

// equipment
const Equipment = () => Part('[data-equipment]', 'the equipment');
Then('he reads that it needs {int} yoga mats', (mats: number) => they(Wait.until(Text.of(Equipment()), includes(`Yoga mats: ${mats}`))));
When('he reports {int} damaged yoga mats', (mats: number) => they(
  Click.on(Button('Report damaged or missing')),
  Select.option('Yoga mats').from(Part('[data-equipment] select[name=equipment]', 'which')),
  Select.option('Damaged').from(Part('[data-equipment] select[name=problem]', 'what is wrong')),
  Enter.theValue(String(mats)).into(Part('[data-equipment] input[name=quantity]', 'how many')),
  Click.on(Button('Send')),
));
Then('he is thanked, the staff will see to it', () => they(Wait.until(TheNotice(), equals('Thank you: the staff will see to it.'))));
Then('no equipment is told', () => they(
  Ensure.that(TheTitle(), equals('Personal training')),
  // time enough for a panel to come
  Wait.for(Duration.ofMilliseconds(500)),
  Ensure.that(Equipment(), not(isPresent())),
));

// who may use the workspace
const Menu = () => PageElements.located(By.css('nav.main-nav a')).describedAs('the menu');
const goesToTheWorkspace = async (person: string, business: string) => {
  opensTheWorkspaceOf(person, business === 'Lucia Núñez' ? 'lucia-nunez' : 'fabien-gerard');
  await actorCalled(person).attemptsTo(Navigate.to('/'), Wait.until(TheTitle(), not(equals(''))));
};
When(/^(\w+) opens the workspace of (Fabien Gérard|Lucia Núñez)(?:, who takes none)?$/, goesToTheWorkspace);
Then('the menu leads to her agenda, not to an availability', () => they(
  Ensure.that(Text.ofAll(Menu()).as((names) => names.map((name) => name.trim())), contain('Agenda')),
  Ensure.that(Text.ofAll(Menu()).as((names) => names.map((name) => name.trim())), not(contain('Availability'))),
));
const SignOut = () => Part('main .no-access a[href="/logout"]', 'the way out');
Then("she is told that her account is not a coach's, and can sign out", () => they(
  Ensure.that(ThePage(), includes("Your account is not a coach's.")),
  Ensure.that(SignOut(), isPresent()),
));
Then('she is told that she is a coach, but not one of Fabien Gérard, and can sign out', () => they(
  Ensure.that(ThePage(), includes("Your account is a coach's, but not one of Fabien Gérard.")),
  Ensure.that(SignOut(), isPresent()),
));
Then('he is told that the workspace is unavailable, not that he has no access', () => they(
  Wait.until(ThePage(), includes('temporarily unavailable')),
  Ensure.that(ThePage(), not(includes('No access'))),
));

Then('he reads once that it is online', () => they(
  Ensure.that(Text.of(Part('.where', 'when and where')).as((text) => text.split('Online').length - 1), equals(1)),
));

Then('he reads that a former client came, and not that it was Alice', () => they(
  Wait.until(ThePage(), includes('Former client')),
  Ensure.that(ThePage(), not(includes('Alice'))),
));
