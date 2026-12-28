import { actorInTheSpotlight, type Activity } from '@serenity-js/core';
import { By, PageElement, Text } from '@serenity-js/web';

/** What several pages of the workspace have in common. */

export const they = (...activities: Activity[]) => actorInTheSpotlight().attemptsTo(...activities);

export const DAY = 86_400_000;
export const inDays = (days: number) => new Date(Date.now() + days * DAY).toISOString().slice(0, 10);

/** Fabien Gérard's clients, as every service's examples know them. */
const CLIENT = '20000000-0000-0000-0000-0000000000';
export const CLIENTS: Record<string, string> = {
  Alice: `${CLIENT}0a`, Bob: `${CLIENT}0b`, Hugo: `${CLIENT}0c`, Carla: `${CLIENT}0d`, Julien: `${CLIENT}02`,
};

export const Part = (css: string, what: string) => PageElement.located(By.css(css)).describedAs(what);
export const Button = (name: string) => PageElement.located(By.cssContainingText('main button', name)).describedAs(`the button "${name}"`);
export const Link = (name: string) => PageElement.located(By.cssContainingText('main a', name)).describedAs(`the link "${name}"`);
export const TheTitle = () => Text.of(Part('main h1', 'the title of the page'));
export const Refusal = () => Part('main p.message[role=alert], main div.message[role=alert]', 'the refusal');
export const TheRefusal = () => Text.of(Refusal());
export const TheNotice = () => Text.of(Part('main [role=status]', 'the notice'));
/** Everything the page says. */
export const ThePage = () => Text.of(Part('main', 'the page')).describedAs('what the page says');
