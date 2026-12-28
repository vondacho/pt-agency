import { Given, Then, When } from '@cucumber/cucumber';
import { Ensure, equals, includes, isGreaterThan, isPresent, not } from '@serenity-js/assertions';
import { actorCalled, notes, Task, Wait } from '@serenity-js/core';
import { By, Click, Enter, isSelected, Navigate, PageElement, PageElements, Select, Selected, Value } from '@serenity-js/web';
import { Button, Part, TheNotice, TheRefusal, they } from './workspace.ts';

const HOURS = 'section.availability-section:nth-of-type(1) .hours-row';
const DAYS_OFF = 'section.availability-section:nth-of-type(2) .hours-row';
/** In the last line of the opening hours or of the days off. */
const InTheLast = (line: string, css: string, what: string) =>
  PageElement.located(By.css(css)).of(PageElements.located(By.css(line)).describedAs('the lines').last()).describedAs(what);
const From = (line: string) => InTheLast(line, ':scope > label:nth-of-type(1) input', 'from');
/** One more line: the page shows it a moment later. */
const add = (button: string, line: string) => Task.where(`#actor presses "${button}"`,
  notes<Lines>().set('lines', PageElements.located(By.css(line)).describedAs('the lines').count()),
  Click.on(Button(button)),
  Wait.until(PageElements.located(By.css(line)).describedAs('the lines').count(), isGreaterThan(notes<Lines>().get('lines'))));
interface Lines { lines: number }
const Save = () => Click.on(Part('main form button[type=submit]', 'the button to save'));

const looksAtTheAvailability = (person: string) => actorCalled(person).attemptsTo(
  Navigate.to('/availability'),
  Wait.until(Part('main form', 'the availability'), isPresent()),
);
Given(/^(\S+) is looking at her availability$/, looksAtTheAvailability);
When(/^(\S+) looks at his availability$/, looksAtTheAvailability);

const Hours = {
  day: () => InTheLast(HOURS, 'select', 'the day'),
  from: () => InTheLast(HOURS, ':scope > label:nth-of-type(2) input', 'from'),
  to: () => InTheLast(HOURS, ':scope > label:nth-of-type(3) input', 'to'),
  online: () => InTheLast(HOURS, '.formats label:nth-of-type(3) input', 'online'),
  home: () => InTheLast(HOURS, '.formats label:nth-of-type(1) input', 'at home'),
};
When('she adds Monday from {word} to {word}, online only, and saves', (from: string, to: string) => they(
  add('Add opening hours', HOURS),
  Select.option('Monday').from(Hours.day()),
  Enter.theValue(from).into(Hours.from()),
  Enter.theValue(to).into(Hours.to()),
  Click.on(Hours.online()),
  Save(),
));
Then('she reads that it is saved', () => they(Wait.until(TheNotice(), equals('Saved.'))));
Then('her last opening hours are Monday from {word} to {word}, online only', (from: string, to: string) => they(
  Ensure.that(Selected.optionIn(Hours.day()), equals('Monday')),
  Ensure.that(Value.of(Hours.from()), equals(from)),
  Ensure.that(Value.of(Hours.to()), equals(to)),
  Ensure.that(Hours.online(), isSelected()),
  Ensure.that(Hours.home(), not(isSelected())),
));
Then('she is told that opening hours end after they start', () => they(Wait.until(TheRefusal(), includes('opening hours ending after they start'))));

const DayOff = {
  add: (from: string, to?: string) => Task.where(`#actor adds ${from}${to ? ` to ${to}` : ''}`,
    add('Add days off', DAYS_OFF),
    Enter.theValue(from).into(From(DAYS_OFF)),
    ...(to ? [Enter.theValue(to).into(InTheLast(DAYS_OFF, 'label:nth-of-type(2) input', 'to'))] : [])),
  at: (line: number, field: number) => Value.of(Part(`${DAYS_OFF}:nth-of-type(${line}) label:nth-of-type(${field}) input`, `date ${field} of days off ${line}`)),
};
When('she adds a week off, then a single day without its end, and saves', () => they(
  DayOff.add('2027-07-05', '2027-07-11'), DayOff.add('2027-08-02'), Save(),
));
Then('both are there, the single day ending the day it starts', () => they(
  Ensure.that(DayOff.at(1, 1), equals('2027-07-05')),
  Ensure.that(DayOff.at(1, 2), equals('2027-07-11')),
  Ensure.that(DayOff.at(2, 1), equals('2027-08-02')),
  Ensure.that(DayOff.at(2, 2), equals('2027-08-02')),
));
Then('he reads that appointments start every {int} minutes', (minutes: number) => they(
  Ensure.that(Selected.optionIn(Part('section.availability-section:nth-of-type(3) select', 'how often appointments start')), equals(`${minutes} minutes`)),
));
