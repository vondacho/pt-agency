import { testConfig } from '@pta/portal-kit';
import { type Recorded, type Reply, Stub } from '@pta/portal-kit/testing';
import { createApp } from '../src/app.ts';
import type { BrandSettings, Config } from '../src/config.ts';

export const ALICE = '20000000-0000-0000-0000-00000000000a';

/** The built-in brand (PT Agency). */
export const BUILT_IN_BRAND: BrandSettings = {
  name: 'PT Agency', tagline: {}, subline: {}, currency: 'CHF', bannerSeconds: 6, bannerPositions: [], defaultLanguage: 'en',
  languages: ['fr', 'en', 'es', 'pt', 'de'], contact: { place: 'PT Agency studio', address: 'Rue du Lac 12\n1003 Lausanne' }, links: {},
};

/**
 * The site against a stub of every service it calls (Keycloak too): francois-marques fixed, the legacy business, unless
 * {@code overrides} say otherwise.
 */
export async function site(overrides: Partial<Config> = {}) {
  const stub = await Stub.start();
  const config: Config = {
    ...testConfig(stub.url, { clientId: 'pta-www', tenant: 'francois-marques' }),
    bookingUrl: stub.url, customerUrl: stub.url, shoppingUrl: stub.url, invoicingUrl: stub.url, trainingUrl: stub.url,
    publicUrl: 'http://localhost:8081', legacyTenant: 'francois-marques',
    registration: { realmUrl: `${stub.url}/realms/pta`, clientId: 'pta-registration', clientSecret: 'test-only' },
    brand: BUILT_IN_BRAND,
    ...overrides,
  };
  const created = createApp(config);
  /** A session with these claims. */
  const as = (sub: string, claims: Record<string, unknown> = {}) =>
    created.signIn.sessionCookie({ sub, preferred_username: sub, ...claims });
  /** Alice, linked by customer_id (the legacy business's). */
  const alice = as('alice', { customer_id: ALICE });
  return { stub, app: created.app, resolver: created.resolver, as, alice };
}

export type Site = Awaited<ReturnType<typeof site>>;

/** An answer to pta-shopping's {@code GET /articles}, by the tags asked (in their order) and whether on sale only. */
export function articles(answer: (tags: string, onSale: string | null) => unknown) {
  return (r: Recorded): Reply => {
    const json = answer(r.query.getAll('tag').join(','), r.query.get('onSale'));
    return json === undefined ? { status: 500 } : { json };
  };
}
