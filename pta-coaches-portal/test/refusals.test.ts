import { ServiceError } from '@pta/portal-kit';
import { describe, expect, it } from 'vitest';
import { REFUSED, relayCoded } from '../src/refusals.ts';

describe('refusals', () => {
  it.each(['de', 'en', 'es', 'fr', 'pt'])('are all said by the pages (%s)', async (language) => {
    // the pages' own project: read as it is, not type-checked with the server
    const texts = await import(new URL(`../webui/src/app/i18n/${language}.ts`, import.meta.url).href);
    const said: Record<string, string> = texts[language].refusals;
    for (const code of REFUSED) expect(said[code], code).toBeTruthy();
    expect(Object.keys(said).sort()).toEqual([...REFUSED].sort());
  });

  it('keep the service’s code, also when it could not do it', () => {
    expect(relayCoded(new ServiceError('customer', 409, { code: 'AlreadyClient', detail: 'A client.' }), 'Unavailable.')).toMatchObject({ status: 409, code: 'AlreadyClient', detail: 'A client.' });
    expect(relayCoded(new ServiceError('customer', 502, { code: 'InvitationNotSent' }), 'Unavailable.')).toMatchObject({ status: 502, code: 'InvitationNotSent', detail: 'Unavailable.' });
    expect(relayCoded(new Error('no answer'), 'Unavailable.').code).toBeUndefined();
  });
});
