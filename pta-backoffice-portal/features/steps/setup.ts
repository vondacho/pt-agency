import { AfterAll, BeforeAll, setDefaultTimeout } from '@cucumber/cucumber';
import { Portal, ServicesPlayed } from '@pta/acceptance';
import { testConfig } from '@pta/portal-kit';
import { rolesClaim } from '@pta/portal-kit/testing';
import { createApp } from '../../src/app.ts';

setDefaultTimeout(60_000);

let services: ServicesPlayed;
let portal: Portal;

/** Fabien Gérard's back office. Dana is of its staff. */
BeforeAll(async () => {
  services = await ServicesPlayed.start('pta-booking', 'pta-customer', 'pta-shopping');
  // not played: the page does without them
  const absent = 'http://127.0.0.1:9';
  const { app, signIn } = createApp({
    ...testConfig(absent, { tenant: 'fabien-gerard' }),
    bookingUrl: services.url('Booking API'), customerUrl: services.url('Customer API'), shoppingUrl: services.url('Shopping API'),
    invoicingUrl: absent, trainingUrl: absent, geocoderUrl: absent, map: { tiles: '', attribution: '', countries: [] },
  });
  portal = await Portal.open(() => ({
    app,
    signedIn: (person) => signIn.sessionCookie({
      sub: person.toLowerCase(), preferred_username: person.toLowerCase(), name: person, ...rolesClaim({ 'fabien-gerard': ['staff'] }),
    }),
  }));
});

AfterAll(async () => {
  await portal?.close();
  await services?.stop();
});
