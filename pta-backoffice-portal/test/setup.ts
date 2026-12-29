import { testConfig } from '@pta/portal-kit';
import type { Config } from '../src/config.ts';
import { rolesClaim, Stub } from '@pta/portal-kit/testing';
import { createApp } from '../src/app.ts';
import type { People } from '../src/team.ts';

/** The back office against a stub of every service it calls; fabien-gerard fixed unless {@code tenant} says otherwise. */
export async function backOffice(tenant: string | undefined = 'fabien-gerard', overrides: Partial<Config> = {}, people?: People) {
  const stub = await Stub.start();
  const created = createApp({
    ...testConfig(stub.url, { tenant }),
    bookingUrl: stub.url, customerUrl: stub.url, shoppingUrl: stub.url, invoicingUrl: stub.url, trainingUrl: stub.url,
    publicUrl: 'https://office.test',
    map: { tiles: 'https://tiles.test/{z}/{x}/{y}.png', attribution: 'Test maps', countries: ['CH'] },
    geocoderUrl: 'http://127.0.0.1:9/search',
    ...overrides,
  }, people);
  /** A session of someone with these roles at these businesses (the roles claim). */
  const as = (user: string, memberships: Record<string, string[]> = {}, claims: Record<string, unknown> = {}, platformRoles: string[] = []) =>
    created.signIn.sessionCookie({
      sub: user, preferred_username: user,
      ...rolesClaim(memberships),
      ...claims,
    }, platformRoles);
  return { stub, app: created.app, resolver: created.resolver, as };
}
