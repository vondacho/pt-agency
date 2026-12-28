import { describe, expect, it } from 'vitest';
import { REFUSALS } from '../src/refusals.ts';

describe('refusals', () => {
  it.each(['de', 'en', 'es', 'fr', 'pt'])('are all said by the pages (%s), with their values', async (language) => {
    // the pages' own project: read as it is, not type-checked with the server
    const texts = await import(new URL(`../webui/src/app/i18n/${language}.ts`, import.meta.url).href);
    const said: Record<string, string> = texts[language].refusals;
    const values = (text: string | undefined) => text?.match(/\{\w+\}/g) ?? [];
    for (const [code, detail] of Object.entries(REFUSALS)) {
      expect(said[code], code).toBeTruthy();
      expect(values(said[code]), code).toEqual(values(detail));
    }
  });
});
