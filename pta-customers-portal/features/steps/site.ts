import { By, PageElement, Text } from '@serenity-js/web';

/** What several pages of the site have in common. */

export const DAY = 86_400_000;
export const inDays = (days: number) => new Date(Date.now() + days * DAY).toISOString().slice(0, 10);

export const Button = (name: string) => PageElement.located(By.cssContainingText('button', name)).describedAs(`the button "${name}"`);
export const Link = (name: string) => PageElement.located(By.cssContainingText('a', name)).describedAs(`the link "${name}"`);
/** What My space says once, of something they came with. */
export const NoticeIn = (part: string, what: string) => PageElement.located(By.css(`${part} [role=status]`)).describedAs(what);
export const Title = () => PageElement.located(By.css('main h1')).describedAs('the title of the page');
export const Refusal = () => PageElement.located(By.css('dialog[open] [role=alert], main [role=alert]')).describedAs('the refusal');
/** Everything the page says; the space of an amount, which keeps it on one line, as any other. */
export const ThePage = () => Text.of(PageElement.located(By.css('main')).describedAs('the page')).replaceAll('\u00a0', ' ').describedAs('what the page says');
/** What the site says of itself, not of a mistake. */
export const Notice = () => PageElement.located(By.css('main [role=status]')).describedAs('the notice');
export const TheTitle = () => Text.of(Title());
export const TheRefusal = () => Text.of(Refusal());
