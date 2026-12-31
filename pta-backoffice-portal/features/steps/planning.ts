import { equals, isPresent, not } from '@serenity-js/assertions';
import { Interaction, Task, Wait } from '@serenity-js/core';
import { By, Click, Enter, Navigate, PageElement, PageElements, Text } from '@serenity-js/web';

/** The planning, as someone of the staff goes through it; a session's page. */

const DAY = 86_400_000;
const inWeeks = (weeks: number) => new Date(Date.now() + weeks * 7 * DAY).toISOString().slice(0, 10);

const Title = () => PageElement.located(By.css('main h1')).describedAs('the title of the page');
const Sessions = () => PageElements.located(By.css('table.list tbody tr td:nth-child(3) a')).describedAs('the sessions planned');
const Button = (name: string) => PageElement.located(By.cssContainingText('button', name)).describedAs(`the button "${name}"`);
const Choice = (name: string) => PageElement.located(By.cssContainingText('label', name)).describedAs(`the choice "${name}"`);

/** What the planning shows. */
export const TheSessionsPlanned = () => Text.ofAll(Sessions()).describedAs('the sessions planned');

/** What the staff is asked before something is done. */
export const TheDialog = () => PageElement.located(By.css('dialog.ask[open]')).describedAs('the question');
const InTheDialog = (css: string, what: string) => PageElement.located(By.css(`dialog.ask[open] ${css}`)).describedAs(what);
export const TheRefusal = () => Text.of(InTheDialog('[role=alert]', 'what is refused'));
/** What they were told before saying yes or no: the question is gone by then. */
let said = '';
export const whatWasSaid = () => said;

export const LookAtThePlanning = {
  /** @param weeks 0: this week, 1: the next one */
  ofTheWeek: (weeks: number) => Task.where(`#actor looks at the planning, ${weeks} week(s) ahead`,
    Navigate.to(`/sessions?view=list&date=${inWeeks(weeks)}`),
    Wait.until(Text.of(Title()), equals('Sessions')),
    // drawn once the sessions, or none, came
    Wait.until(PageElement.located(By.css('pta-sessions-list')), isPresent())),
};

export const OpenTheSession = {
  called: (name: string, weeks: number) => Task.where(`#actor opens "${name}"`,
    LookAtThePlanning.ofTheWeek(weeks),
    Click.on(PageElement.located(By.cssContainingText('table.list td a', name)).describedAs(`the session "${name}"`)),
    Wait.until(Button('Cancel the session'), isPresent())),
};

const ReadTheQuestion = () => Interaction.where('#actor reads what is asked', async (actor) => {
  said = await actor.answer(Text.of(TheDialog()));
});
/** The question, read, then answered yes. */
export const tell = (yes: string, word?: string) => Task.where(`#actor says yes${word ? `, with the word "${word}"` : ''}`,
  Wait.until(TheDialog(), isPresent()),
  ReadTheQuestion(),
  ...(word ? [Enter.theValue(word).into(InTheDialog('textarea[name=word]', 'the word to the clients'))] : []),
  Click.on(PageElement.located(By.cssContainingText('dialog.ask[open] button', yes)).describedAs(`"${yes}"`)));

export const CancelTheSession = {
  sayingYes: () => Task.where('#actor cancels the session, and says yes',
    Click.on(Button('Cancel the session')),
    tell('Yes, cancel'),
    // back to the planning
    Wait.until(Text.of(Title()), equals('Sessions'))),
  /** Whatever comes of it. */
  withTheLaterOnes: (word: string) => Task.where('#actor cancels the session and the later ones of its series',
    Click.on(Choice('This one and the following')),
    Click.on(Button('Cancel this one and the following')),
    tell('Yes, cancel', word)),
  sayingNo: () => Task.where('#actor starts cancelling the session, then says no',
    Click.on(Button('Cancel the session')),
    Click.on(PageElement.located(By.cssContainingText('dialog.ask[open] button', 'Keep it')).describedAs('"Keep it"')),
    Wait.until(TheDialog(), not(isPresent()))),
};

const Field = (name: string) => PageElement.located(By.css(`form [formcontrolname=${name}]`)).describedAs(`the ${name}`);
const SaveIt = () => Click.on(Button('Save'));
export const TheNotice = () => Text.of(PageElement.located(By.css('.message[role=status]')).describedAs('what the page says'));

export const ChangeTheSession = {
  toTheHour: (start: string, stop: string, word: string) => Task.where(`#actor moves the session to ${start}`,
    Enter.theValue(start).into(Field('start')),
    Enter.theValue(stop).into(Field('stop')),
    SaveIt(),
    tell('Save', word)),
  note: (note: string) => Task.where('#actor changes its note',
    Enter.theValue(note).into(Field('note')),
    SaveIt()),
};
