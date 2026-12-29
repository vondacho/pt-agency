import { readFileSync } from 'node:fs';
import { type Actor, type Cast, TakeNotes } from '@serenity-js/core';
import { BrowseTheWebWithPlaywright } from '@serenity-js/playwright';
import type { Browser } from 'playwright-core';

export interface Person {
  firstName: string;
  lastName: string;
  email: string;
  password: string;
}

const setup = JSON.parse(readFileSync(new URL('../../pta-auth/zitadel/setup/dev.json', import.meta.url), 'utf8')) as {
  users: Array<{ email: string; givenName: string; familyName: string; password: string }>;
};
/** Whoever the platform starts with, in development: Alice, Dana, Marco, Fabien, Olga... */
const known = new Map<string, Person>(setup.users.map((user) => [user.givenName, {
  firstName: user.givenName, lastName: user.familyName, email: user.email, password: user.password,
}]));
const newcomers = new Map<string, Person>();

/** Someone the platform has never seen, with an address of their own at each run. */
export function newcomer(firstName: string, lastName: string): Person {
  const person = {
    firstName, lastName, email: `${firstName.toLowerCase()}.${Date.now().toString(36)}@example.ch`,
    // for the time of a journey, on a platform thrown away after it
    password: 'A-journey-2026!',
  };
  newcomers.set(firstName, person);
  return person;
}

export function personCalled(firstName: string): Person {
  const person = newcomers.get(firstName) ?? known.get(firstName);
  if (!person) throw new Error(`Nobody is called ${firstName}: neither in dev.json nor new`);
  return person;
}

/** Everyone comes with a browser of their own, in their language, and signs in for real. */
export class People implements Cast {
  private readonly languages = new Map<string, string>();

  constructor(private readonly browser: Browser) {}

  /** To say before they do anything; English otherwise. */
  speaks(person: string, language: string): void {
    this.languages.set(person, language);
  }

  forget(): void {
    this.languages.clear();
    newcomers.clear();
  }

  prepare(actor: Actor): Actor {
    return actor.whoCan(TakeNotes.usingAnEmptyNotepad(), BrowseTheWebWithPlaywright.using(this.browser, {
      viewport: { width: 1280, height: 900 },
      locale: this.languages.get(actor.name) ?? 'en',
      timezoneId: Intl.DateTimeFormat().resolvedOptions().timeZone,
    }));
  }
}
