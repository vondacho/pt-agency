import { equals, isPresent } from '@serenity-js/assertions';
import { Task, Wait } from '@serenity-js/core';
import { By, Click, ModalDialog, Navigate, PageElement, PageElements, Text } from '@serenity-js/web';

/** The planning, as someone of the staff goes through it; a session's page. */

const DAY = 86_400_000;
const inWeeks = (weeks: number) => new Date(Date.now() + weeks * 7 * DAY).toISOString().slice(0, 10);

const Title = () => PageElement.located(By.css('main h1')).describedAs('the title of the page');
const Sessions = () => PageElements.located(By.css('table.list tbody tr td:nth-child(3) a')).describedAs('the sessions planned');
const Button = (name: string) => PageElement.located(By.cssContainingText('button', name)).describedAs(`the button "${name}"`);
const Choice = (name: string) => PageElement.located(By.cssContainingText('label', name)).describedAs(`the choice "${name}"`);

/** What the planning shows. */
export const TheSessionsPlanned = () => Text.ofAll(Sessions()).describedAs('the sessions planned');

/** What the staff was told before saying yes or no. */
export const TheWarning = () => ModalDialog.lastDialogMessage();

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

export const CancelTheSession = {
  sayingYes: (button = 'Cancel the session') => Task.where('#actor cancels the session, and says yes',
    ModalDialog.acceptNext(),
    Click.on(Button(button)),
    // back to the planning
    Wait.until(Text.of(Title()), equals('Sessions'))),
  withTheLaterOnes: () => Task.where('#actor cancels the session and the later ones of its series',
    Click.on(Choice('This one and the following')),
    CancelTheSession.sayingYes('Cancel this one and the following')),
  sayingNo: () => Task.where('#actor starts cancelling the session, then says no',
    ModalDialog.dismissNext(),
    Click.on(Button('Cancel the session'))),
};
