import { testConfig } from '@pta/portal-kit';
import { Stub } from '@pta/portal-kit/testing';
import { createApp } from '../src/app.ts';

/** The back office against a stub of every service it calls; francois-marques fixed unless {@code tenant} says otherwise. */
export async function backOffice(tenant: string | undefined = 'francois-marques') {
  const stub = await Stub.start();
  const created = createApp({
    ...testConfig(stub.url, { clientId: 'pta-backoffice', tenant }),
    bookingUrl: stub.url, customerUrl: stub.url, shoppingUrl: stub.url, invoicingUrl: stub.url, trainingUrl: stub.url,
    publicUrl: 'https://office.test',
  });
  /** A session of someone with these roles at these businesses (the organization claim). */
  const as = (user: string, memberships: Record<string, string[]> = {}, claims: Record<string, unknown> = {}, realmRoles: string[] = []) =>
    created.signIn.sessionCookie({
      sub: user, preferred_username: user,
      organization: Object.fromEntries(Object.entries(memberships).map(([b, roles]) => [b, { groups: roles.map((r) => `/${r}`) }])),
      ...claims,
    }, realmRoles);
  return { stub, app: created.app, resolver: created.resolver, as };
}
