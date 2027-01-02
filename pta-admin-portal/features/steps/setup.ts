import { After, AfterAll, BeforeAll, setDefaultTimeout } from '@cucumber/cucumber';
import { Portal, ServicesPlayed } from '@pta/acceptance';
import '@pta/acceptance/protected-pages';
import { testConfig } from '@pta/portal-kit';
import { rolesClaim } from '@pta/portal-kit/testing';
import { createApp } from '../../src/app.ts';
import { Accounts } from './accounts.ts';

setDefaultTimeout(60_000);

let services: ServicesPlayed;
export let portal: Portal;

/** Who has an account, what they are where, and which roles there are. */
export const accounts = new Accounts();

/** The platform operator's console: Olga is the operator, Dana the staff of a business. */
BeforeAll(async () => {
  services = await ServicesPlayed.start('pta-tenant', 'pta-invoicing', 'pta-customer');
  const { app, signIn } = createApp({
    ...testConfig(services.url('Tenant API')),
    invoicingUrl: services.url('Invoicing API'), customerUrl: services.url('Customer API'), portalOrigin: 'https://{host}',
    zitadel: { clientId: 'played', clientSecret: 'played', projectId: 'played' },
  }, accounts);
  portal = await Portal.open(() => ({
    app,
    signedIn: (person) => signIn.sessionCookie({
      sub: person.toLowerCase(), preferred_username: person.toLowerCase(), name: person, ...rolesClaim({}, accounts.rolesOf(person)),
    }, accounts.rolesOf(person).filter((role) => !role.includes(':'))),
  }));
});

AfterAll(async () => {
  await portal?.close();
  await services?.stop();
});

const OPERATIONS = {
  businesses: ['pta-tenant', 'Tenant API', 'GET /tenants'],
  'brand files': ['pta-tenant', 'Tenant API', 'GET /tenants/{id}/assets'],
  'the news of a second factor removed': ['pta-customer', 'Customer API', 'POST /second-factor-removals'],
  payments: ['pta-invoicing', 'Invoicing API', 'GET /platform/fees'],
} as const;
const broken = new Set<keyof typeof OPERATIONS>();

export async function stops(what: keyof typeof OPERATIONS): Promise<void> {
  broken.add(what);
  const [module, api, operation] = OPERATIONS[what];
  await services.outOfOrder(module, api, operation);
}

export async function works(what: keyof typeof OPERATIONS): Promise<void> {
  broken.delete(what);
  await services.inOrder(OPERATIONS[what][0]);
}

const brandFile = (name: string) => `${services.url('Tenant API')}/tenants/fabien-gerard/assets/${name}`;
export async function hasFile(name: string): Promise<void> {
  const added = await fetch(brandFile(name), { method: 'PUT', body: '<svg xmlns="http://www.w3.org/2000/svg"/>' });
  if (!added.ok) throw new Error(`${name} was not added: ${added.status}`);
}

After(async () => {
  accounts.forget();
  portal.forget();
  for (const what of [...broken]) await works(what);
  // the examples remember which files were added
  for (const name of ['logo.svg', 'theme.css']) await fetch(brandFile(name), { method: 'DELETE' });
});
