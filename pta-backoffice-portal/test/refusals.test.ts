import { describe, expect, it } from 'vitest';
import { REFUSED } from '../src/refusals.ts';

describe('refusals', () => {
  it.each(['de', 'en', 'es', 'fr', 'pt'])('are all said by the pages (%s)', async (language) => {
    // the pages' own project: read as it is, not type-checked with the server
    const texts = await import(new URL(`../webui/src/app/i18n/${language}.ts`, import.meta.url).href);
    const said: Record<string, string> = texts[language].refusals;
    expect(Object.keys(said).sort()).toEqual(Object.keys(REFUSED).sort());
    expect(Object.values(said).every(Boolean)).toBe(true);
  });
});
