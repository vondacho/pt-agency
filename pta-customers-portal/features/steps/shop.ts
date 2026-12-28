import { equals, isPresent } from '@serenity-js/assertions';
import { Task, Wait } from '@serenity-js/core';
import { By, Navigate, PageElement } from '@serenity-js/web';
import { TheTitle } from './site.ts';

/** pta-shopping's articles, by their names. */
const ARTICLES: Record<string, string> = {
  'Unlimited pass': '50000000-0000-0000-0000-000000000001',
  'Monthly group pass': '50000000-0000-0000-0000-000000000003',
  '10-session group card': '50000000-0000-0000-0000-000000000004',
  'Trial week': '50000000-0000-0000-0000-000000000005',
};
export const item = (name: string) => `article[data-article="${ARTICLES[name]}"]`;
export const Item = (name: string) => PageElement.located(By.css(item(name))).describedAs(`the ${name}`);
export const InItem = (name: string, button: string) => PageElement.located(By.cssContainingText(`${item(name)} button`, button)).describedAs(`"${button}"`);

export const LookAt = {
  theShop: () => Task.where('#actor looks at the shop',
    Navigate.to('/shop'),
    Wait.until(Item('Unlimited pass'), isPresent())),
  mySpace: () => Task.where('#actor looks at My space',
    Navigate.to('/'),
    Wait.until(TheTitle(), equals('My space'))),
};
