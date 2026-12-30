import { Given, Then, When } from '@cucumber/cucumber';
import { Ensure, equals, isPresent } from '@serenity-js/assertions';
import { type Activity, actorCalled, actorInTheSpotlight, Check, Wait } from '@serenity-js/core';
import { By, Click, ExecuteScript, LastScriptExecution, Navigate, PageElement, isVisible, PageElements, Text } from '@serenity-js/web';

const they = (...activities: Activity[]) => actorInTheSpotlight().attemptsTo(...activities);
const Part = (css: string, what: string) => PageElement.located(By.css(css)).describedAs(what);
const MenuButton = () => Part('.site-header .menu-toggle', 'the menu button');
const Pages = () => Text.ofAll(PageElements.located(By.css('#main-menu a'))).describedAs('the pages of the menu')
  .as((names) => names.map((name) => name.replace(/\s*\d+$/, '').trim()));

/** What the header's parts have wrong, asked in the browser: out of the header, or one over the other. */
const BADLY_PLACED = `
  const header = document.querySelector('.site-header').getBoundingClientRect();
  const links = [...document.querySelectorAll('#main-menu a')];
  const parts = [...links, ...document.querySelectorAll('.site-header :is(.logo, .brand-name, .menu-toggle, .theme, .langs, .me, .sign)')]
    .map((part) => ({ name: part.textContent.trim() || part.className, box: part.getBoundingClientRect() }))
    .filter(({ box }) => box.width > 0);
  const cut = parts.filter(({ box }) => box.top < header.top || box.bottom > header.bottom || box.left < 0 || box.right > innerWidth)
    .map(({ name }) => name + ' is cut');
  const over = (a, b) => a.left < b.right - 1 && b.left < a.right - 1 && a.top < b.bottom - 1 && b.top < a.bottom - 1;
  const covered = parts.flatMap((a, i) => parts.slice(i + 1).filter((b) => over(a.box, b.box)).map((b) => a.name + ' covers ' + b.name));
  // a computer has the pages on one line; a phone, one under the other
  const lines = new Set(links.map((link) => Math.round(link.getBoundingClientRect().top))).size;
  return [...cut, ...covered, ...(innerWidth >= 1024 && lines > 1 ? ['the menu takes ' + lines + ' lines'] : [])];`;

const LANGUAGES: Record<string, string> = { English: 'en', German: 'de', French: 'fr' };
Given(/^Fabien reads the back office in (\w+)$/, (language: string) => actorCalled('Fabien').attemptsTo(
  Navigate.to('/payments'),
  Check.whether(MenuButton(), isVisible()).andIfSo(Click.on(MenuButton())),
  Click.on(Part(`.site-header .lang[lang=${LANGUAGES[language]}]`, language)),
));
When('he looks at the menu', () => they(Wait.until(Part('#main-menu a:first-child', 'the menu'), isVisible())));
Then('he sees his {int} pages, from {string} to {string}', (count: number, first: string, last: string) => they(
  Wait.until(Pages().as((names) => [names.length, names[0], names.at(-1)]), equals([count, first, last]))));
Then('nothing in the header is cut, and nothing covers anything else', () => they(
  Ensure.that(Part('.site-header', 'the header'), isPresent()),
  ExecuteScript.sync(BADLY_PLACED),
  Ensure.that(LastScriptExecution.result<string[]>(), equals([])),
));
