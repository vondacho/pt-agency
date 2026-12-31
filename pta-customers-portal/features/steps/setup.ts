import { After, AfterAll, BeforeAll, Given, setDefaultTimeout } from '@cucumber/cucumber';
import { MAP_HOST, Portal, ServicesPlayed } from '@pta/acceptance';
import '@pta/acceptance/protected-pages';
import { testConfig } from '@pta/portal-kit';
import { actorCalled } from '@serenity-js/core';
import { createApp } from '../../src/app.ts';
import type { ZitadelAccounts } from '../../src/accounts.ts';
import { BUILT_IN_BRAND, linkedTo } from '../../test/setup.ts';
import { Accounts } from './accounts.ts';

setDefaultTimeout(60_000);

const CLIENT = '20000000-0000-0000-0000-0000000000';
/** Fabien Gérard's clients, as pta-customer knows them, then who is no client yet, or not known to be one. Lena only visits. */
export const accounts = new Accounts({
  Alice: { client: `${CLIENT}0a`, lastName: 'Martin', email: 'alice@example.ch' },
  Bob: { client: `${CLIENT}0b`, lastName: 'Keller', email: 'bob@example.ch' },
  Hugo: { client: `${CLIENT}0c`, lastName: 'Weber', email: 'hugo@example.ch' },
  Carla: { client: `${CLIENT}0d`, lastName: 'Bianchi', email: 'carla@example.ch' },
  Emma: { client: `${CLIENT}0f`, lastName: 'Rossi', email: 'emma@example.ch' },
  Emil: { client: `${CLIENT}10`, lastName: 'Frei', email: 'emil@example.ch' },
  Julien: { client: `${CLIENT}02`, lastName: 'Favre', email: 'julien@example.ch' },
  Mila: { lastName: 'Novak', email: 'mila@example.ch' },
  Nora: { lastName: 'Fischer', email: 'nora@example.ch' },
  Theo: { lastName: 'Blanc', email: 'theo@example.ch', unconfirmed: true },
});

let services: ServicesPlayed;
let portal: Portal;

BeforeAll(async () => {
  services = await ServicesPlayed.start('pta-booking', 'pta-customer', 'pta-shopping', 'pta-invoicing', 'pta-training');
  // not played: the pages do without it
  const absent = 'http://127.0.0.1:9';
  portal = await Portal.open((address) => {
    const { app, signIn } = createApp({
      ...testConfig(absent, { tenant: 'fabien-gerard' }),
      bookingUrl: services.url('Booking API'), customerUrl: services.url('Customer API'), shoppingUrl: services.url('Shopping API'),
      invoicingUrl: services.url('Invoicing API'), trainingUrl: services.url('Training API'),
      publicUrl: address, map: { tiles: `http://${MAP_HOST}/{z}/{x}/{y}`, attribution: '', countries: ['CH', 'LI'] },
      registration: { clientId: 'pta-registration', clientSecret: 'test-only' }, brand: BUILT_IN_BRAND,
    }, accounts as unknown as ZitadelAccounts);
    const cookieOf = (person: string) => {
      const client = accounts.clientOf(person);
      return signIn.sessionCookie({ ...accounts.claims(person), ...(client ? linkedTo({ 'fabien-gerard': client }) : {}) });
    };
    return {
      app: accounts.before(app, cookieOf),
      signedIn: (person) => (accounts.isSignedIn(person) ? cookieOf(person) : undefined),
    };
  });
});

AfterAll(async () => {
  await portal?.close();
  await services?.stop();
});

Given(/^(\w+) reads the site in French$/, (person: string) => {
  portal.speaks(person, 'fr');
  actorCalled(person);
});

Given(/^(\w+) is not signed in$/, (person: string) => accounts.signOut(person));

/** What does not answer in the scenario, and where it is asked. */
const ASKED = {
  payments: ['pta-invoicing', 'Invoicing API', 'GET /customers/{id}/orders'],
  packs: ['pta-training', 'Training API', 'GET /customers/{customer}/packs'],
  rewards: ['pta-customer', 'Customer API', 'GET /rewards'],
  health: ['pta-training', 'Training API', 'GET /customers/{customer}/anamnesis/history'],
  closure: ['pta-customer', 'Customer API', 'GET /customers/{id}/closure'],
  invitations: ['pta-customer', 'Customer API', 'POST /invitations/acceptance'],
} as const;
const outOfOrder = new Set<string>();

async function noAnswer(what: keyof typeof ASKED): Promise<void> {
  const [module, api, operation] = ASKED[what];
  outOfOrder.add(module);
  await services.outOfOrder(module, api, operation);
}
/** Everything answers again. */
export async function answered(): Promise<void> {
  for (const module of outOfOrder) await services.inOrder(module);
  outOfOrder.clear();
}

Given('the payments cannot be read', () => noAnswer('payments'));
Given('the packs of exercises cannot be read', () => noAnswer('packs'));
Given('the training profiles cannot be read', () => noAnswer('health'));
Given('the rewards cannot be read', () => noAnswer('rewards'));
Given('what closing an account changes cannot be read', () => noAnswer('closure'));
Given('invitations cannot be used for now', () => noAnswer('invitations'));

/** pta-customer remembers whose account was closed: Alice's is open in the other scenarios. */
const aliceAt = () => `${services.url('Customer API')}/customers/${CLIENT}0a/closure`;
Given('Alice closed her account', async () => {
  const closed = await fetch(aliceAt(), { method: 'POST', headers: { 'Content-Type': 'application/json', 'X-PTA-Tenant': 'fabien-gerard' }, body: '{"by":"CLIENT"}' });
  if (!closed.ok) throw new Error(`Alice's account could not be closed: ${closed.status}`);
  actorCalled('Alice');
});
After({ tags: '@closing' }, async () => {
  await fetch(`${aliceAt()}?by=OWNER`, { method: 'DELETE', headers: { 'X-PTA-Tenant': 'fabien-gerard' } });
});

After(async () => {
  portal.forget();
  accounts.forget();
  await answered();
});
