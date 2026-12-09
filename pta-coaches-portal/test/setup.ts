import { testConfig } from '@pta/portal-kit';
import { Stub } from '@pta/portal-kit/testing';
import { createApp } from '../src/app.ts';

export const LEA = 'c0000000-0000-0000-0000-000000000001';
export const MARCO = 'c0000000-0000-0000-0000-000000000002';
export const LEA_HERE = '61000000-0000-0000-0000-000000000002';

/** The workspace against a stub of every service it calls; luisa-castaneda fixed unless {@code tenant} says otherwise. */
export async function workspace(tenant = 'luisa-castaneda') {
  const stub = await Stub.start();
  const created = createApp({
    ...testConfig(stub.url, { clientId: 'pta-workspace', tenant }), bookingUrl: stub.url, customerUrl: stub.url, trainingUrl: stub.url,
  });
  /** A session of someone with these roles at these businesses (the organization claim). */
  const as = (sub: string, memberships: Record<string, string[]> = {}, claims: Record<string, unknown> = {}) =>
    created.signIn.sessionCookie({
      sub, preferred_username: sub,
      organization: Object.fromEntries(Object.entries(memberships).map(([b, roles]) => [b, { groups: roles.map((r) => `/${r}`) }])),
      ...claims,
    });
  return { stub, app: created.app, resolver: created.resolver, as };
}

export type Workspace = Awaited<ReturnType<typeof workspace>>;
