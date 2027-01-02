import { testConfig } from '@pta/portal-kit';
import { type Recorded, type Reply, Stub } from '@pta/portal-kit/testing';
import { createApp } from '../src/app.ts';
import type { BrandSettings, Config } from '../src/config.ts';
import { participantKey } from '@pta/portal-kit';
import { METADATA_CLAIM } from '../src/participant.ts';

export const ALICE = '20000000-0000-0000-0000-00000000000a';

/** The built-in brand (Operhythm). */
export const BUILT_IN_BRAND: BrandSettings = {
  name: 'Operhythm', tagline: {}, subline: {}, currency: 'CHF', bannerSeconds: 6, bannerPositions: [], defaultLanguage: 'en',
  languages: ['fr', 'en', 'es', 'pt', 'de'], contact: { place: 'Operhythm studio', address: 'Rue du Lac 12\n1003 Lausanne' }, links: {},
};

/**
 * The site against a stub of every service it calls (Zitadel too): fabien-gerard fixed, unless {@code overrides} say
 * otherwise.
 */
export async function site(overrides: Partial<Config> = {}) {
  const stub = await Stub.start();
  const config: Config = {
    ...testConfig(stub.url, { tenant: 'fabien-gerard' }),
    bookingUrl: stub.url, customerUrl: stub.url, shoppingUrl: stub.url, invoicingUrl: stub.url, trainingUrl: stub.url,
    publicUrl: 'http://localhost:8081',
    map: { tiles: 'https://tiles.test/{z}/{x}/{y}.png', attribution: 'Test maps', countries: ['CH'] },
    registration: { clientId: 'pta-registration', clientSecret: 'test-only' },
    brand: BUILT_IN_BRAND,
    ...overrides,
  };
  const created = createApp(config);
  /** A session with these claims. */
  const as = (sub: string, claims: Record<string, unknown> = {}) =>
    created.signIn.sessionCookie({ sub, preferred_username: sub, ...claims });
  /** Alice, linked to her participant of fabien-gerard. */
  const alice = as('alice', linkedTo({ 'fabien-gerard': ALICE }));
  return { stub, app: created.app, resolver: created.resolver, as, alice };
}

/** The metadata claim of an account linked to these participants, by business (base64url values, as in a token). */
export function linkedTo(participants: Record<string, string>): Record<string, unknown> {
  return { [METADATA_CLAIM]: Object.fromEntries(Object.entries(participants)
    .map(([business, id]) => [participantKey(business), Buffer.from(id).toString('base64url')])) };
}

export type Site = Awaited<ReturnType<typeof site>>;

/** An answer to pta-shopping's {@code GET /articles}, by the tags asked (in their order) and whether on sale only. */
export function articles(answer: (tags: string, onSale: string | null) => unknown) {
  return (r: Recorded): Reply => {
    const json = answer(r.query.getAll('tag').join(','), r.query.get('onSale'));
    return json === undefined ? { status: 500 } : { json };
  };
}
