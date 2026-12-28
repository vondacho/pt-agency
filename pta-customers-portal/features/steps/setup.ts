import { After, AfterAll, BeforeAll, Given, setDefaultTimeout } from '@cucumber/cucumber';
import { Portal, ServicesPlayed } from '@pta/acceptance';
import { testConfig } from '@pta/portal-kit';
import { actorCalled } from '@serenity-js/core';
import { createApp } from '../../src/app.ts';
import { BUILT_IN_BRAND, linkedTo } from '../../test/setup.ts';

setDefaultTimeout(60_000);

/** Fabien Gérard's clients, as pta-customer knows them. Lena is none of them: she only visits. */
const CLIENTS: Record<string, string> = {
  Alice: '20000000-0000-0000-0000-00000000000a',
  Bob: '20000000-0000-0000-0000-00000000000b',
  Hugo: '20000000-0000-0000-0000-00000000000c',
  Carla: '20000000-0000-0000-0000-00000000000d',
  Julien: '20000000-0000-0000-0000-000000000002',
};

let services: ServicesPlayed;
let portal: Portal;

BeforeAll(async () => {
  services = await ServicesPlayed.start('pta-booking', 'pta-customer', 'pta-shopping', 'pta-invoicing');
  // not played: the pages do without it
  const absent = 'http://127.0.0.1:9';
  portal = await Portal.open((address) => {
    const { app, signIn } = createApp({
      ...testConfig(absent, { tenant: 'fabien-gerard' }),
      bookingUrl: services.url('Booking API'), customerUrl: services.url('Customer API'), shoppingUrl: services.url('Shopping API'),
      invoicingUrl: services.url('Invoicing API'), trainingUrl: absent,
      publicUrl: address, map: { tiles: '', attribution: '', countries: [] },
      registration: { clientId: 'pta-registration', clientSecret: 'test-only' }, brand: BUILT_IN_BRAND,
    });
    return {
      app,
      signedIn: (person) => CLIENTS[person] && signIn.sessionCookie({
        sub: person.toLowerCase(), preferred_username: person.toLowerCase(), given_name: person, ...linkedTo({ 'fabien-gerard': CLIENTS[person] }),
      }),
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

const PAYMENTS = 'GET /customers/{id}/orders';
let outOfOrder = false;
Given('the payments cannot be read', async () => {
  outOfOrder = true;
  await services.outOfOrder('pta-invoicing', 'Invoicing API', PAYMENTS);
});

After(async () => {
  portal.forget();
  if (outOfOrder) await services.inOrder('pta-invoicing');
  outOfOrder = false;
});
