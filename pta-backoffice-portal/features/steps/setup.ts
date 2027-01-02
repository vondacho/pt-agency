import { After, AfterAll, BeforeAll, setDefaultTimeout } from '@cucumber/cucumber';
import { Portal, ServicesPlayed } from '@pta/acceptance';
import '@pta/acceptance/protected-pages';
import { testConfig } from '@pta/portal-kit';
import { rolesClaim } from '@pta/portal-kit/testing';
import { createApp } from '../../src/app.ts';
import { Accounts } from './accounts.ts';

setDefaultTimeout(60_000);

let services: ServicesPlayed;
let portal: Portal;

/** Who has an account, and what they are where. */
export const accounts = new Accounts();

/** Fabien Gérard's back office: he owns the business, Dana is of its staff. */
BeforeAll(async () => {
  services = await ServicesPlayed.start('pta-booking', 'pta-customer', 'pta-invoicing', 'pta-shopping', 'pta-tenant');
  // not played: the page does without them
  const absent = 'http://127.0.0.1:9';
  const { app, signIn } = createApp({
    ...testConfig(absent, { tenant: 'fabien-gerard' }),
    bookingUrl: services.url('Booking API'), customerUrl: services.url('Customer API'), shoppingUrl: services.url('Shopping API'),
    invoicingUrl: services.url('Invoicing API'), tenantUrl: services.url('Tenant API'), trainingUrl: absent, geocoderUrl: absent, map: { tiles: '', attribution: '', countries: [] },
  }, accounts);
  portal = await Portal.open(() => ({
    app,
    signedIn: (person) => signIn.sessionCookie({
      sub: person.toLowerCase(), preferred_username: person.toLowerCase(), name: person, ...rolesClaim({}, accounts.rolesOf(person)),
    }),
  }));
});

AfterAll(async () => {
  await portal?.close();
  await services?.stop();
});

let instructorsRefused = false;
/** Whether pta-booking takes a new instructor. */
export async function instructorsCanBeAdded(yes: boolean): Promise<void> {
  instructorsRefused = !yes;
  if (yes) await services.inOrder('pta-booking');
  else await services.outOfOrder('pta-booking', 'Booking API', 'POST /instructors');
}

/** What pta-booking says of its instructors, asked past the back office. */
export async function instructors(): Promise<{ id: string; name: string; account?: string }[]> {
  return (await fetch(`${services.url('Booking API')}/instructors/accounts`, { headers: { 'X-PTA-Tenant': 'fabien-gerard' } })).json() as Promise<{ id: string; name: string; account?: string }[]>;
}

let namesRefused = false;
/** Whether pta-customer says who the clients are. */
export async function namesCanBeRead(yes: boolean): Promise<void> {
  if (yes === !namesRefused) return;
  namesRefused = !yes;
  if (yes) await services.inOrder('pta-customer');
  else await services.outOfOrder('pta-customer', 'Customer API', 'GET /customers');
}

let emailsRefused = false;
/** Whether pta-customer can tell someone that their second factor was removed. */
export async function emailsLeave(yes: boolean): Promise<void> {
  emailsRefused = !yes;
  if (yes) await services.inOrder('pta-customer');
  else await services.outOfOrder('pta-customer', 'Customer API', 'POST /second-factor-removals');
}

let paymentsChanged = false;
/** What pta-invoicing says of the payments: that there are none, or nothing at all. */
export async function payments(are: 'none' | 'unreadable'): Promise<void> {
  paymentsChanged = true;
  if (are === 'none') await services.answersWith('pta-invoicing', 'Invoicing API', 'GET /payments', 'Nobody paid yet');
  else await services.outOfOrder('pta-invoicing', 'Invoicing API', 'GET /payments');
}
/** pta-invoicing does not say what was paid and is to be collected. */
export async function ordersUnreadable(): Promise<void> {
  paymentsChanged = true;
  await services.outOfOrder('pta-invoicing', 'Invoicing API', 'GET /orders/to-collect');
}
After('@payment or @closing', async () => {
  if (paymentsChanged) await services.inOrder('pta-invoicing');
  paymentsChanged = false;
});

After('@team', async () => {
  accounts.forget();
  if (instructorsRefused) await instructorsCanBeAdded(true);
  if (emailsRefused) await emailsLeave(true);
  await backToTheBeginning();
});
/** pta-customer's examples remember whose account was closed: Alice's is open in the other scenarios. */
After('@closing', async () => {
  await fetch(`${services.url('Customer API')}/customers/20000000-0000-0000-0000-00000000000a/closure?by=OWNER`,
    { method: 'DELETE', headers: { 'X-PTA-Tenant': 'fabien-gerard' } });
});
After('@planning', () => backToTheBeginning());

/** The examples remember who came and left, and what was cancelled. */
async function backToTheBeginning(): Promise<void> {
  await fetch(`${services.url('Booking API')}/instructors`, {
    method: 'POST', headers: { 'Content-Type': 'application/json', 'X-PTA-Tenant': 'fabien-gerard' },
    body: JSON.stringify({ name: 'Léa Dubois', account: 'c0000000-0000-0000-0000-000000000001' }),
  });
}
