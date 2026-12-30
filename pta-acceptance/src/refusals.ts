import type { Browser } from 'playwright-core';

const refused: string[] = [];

/** The browser, whose every window is listened to for what a page tries and its own policy refuses. */
export function listening(browser: Browser): Browser {
  const newContext = browser.newContext.bind(browser);
  browser.newContext = async (options) => {
    const context = await newContext(options);
    context.on('console', (message) => {
      if (/Content.Security.Policy/i.test(message.text())) refused.push(`${message.location().url}: ${message.text()}`);
    });
    return context;
  };
  return browser;
}

/** What was refused since it was last asked, as the browser says it: nothing, unless a scenario means it. */
export const refusals = (): string[] => refused.splice(0);

/** Fails when a page tried what its policy refuses. */
export function nothingRefused(): void {
  const found = refusals();
  if (found.length) throw new Error(`a page tried what its policy refuses:\n${found.join('\n')}`);
}
