import type { RequestListener } from 'node:http';
import { After, AfterAll, BeforeAll, Given, setDefaultTimeout } from '@cucumber/cucumber';
import { Portal, ServicesPlayed } from '@pta/acceptance';
import { testConfig } from '@pta/portal-kit';
import { rolesClaim } from '@pta/portal-kit/testing';
import { createApp } from '../../src/app.ts';

setDefaultTimeout(60_000);

const FABIEN = 'fabien-gerard';
const LUCIA = 'lucia-nunez';
/** Who has an account, and the businesses whose coach they are. Alice is a client of Fabien Gérard's. */
const PEOPLE: Record<string, { account: string; coaches: string[] }> = {
  Marco: { account: 'c0000000-0000-0000-0000-000000000002', coaches: [FABIEN] },
  Léa: { account: 'c0000000-0000-0000-0000-000000000001', coaches: [FABIEN, LUCIA] },
  Lucia: { account: 'c0000000-0000-0000-0000-000000000003', coaches: [LUCIA] },
  Alice: { account: '20000000-0000-0000-0000-00000000000a', coaches: [] },
};

let services: ServicesPlayed;
let portal: Portal;
/** The business whose workspace each session cookie opens: one server for all of them, each at its own host. */
const workspaces = new Map<string, string>();
const elsewhere = new Map<string, string>();

/** Their browser opens this business's workspace, not Fabien Gérard's: to say before they do anything. */
export const opensTheWorkspaceOf = (person: string, business: string) => elsewhere.set(person, business);

BeforeAll(async () => {
  services = await ServicesPlayed.start('pta-booking', 'pta-customer', 'pta-training', 'pta-tenant');
  // not played: no page of these scenarios asks it
  const absent = 'http://127.0.0.1:9';
  portal = await Portal.open((address) => {
    const { app, signIn } = createApp({
      ...testConfig(absent, { tenant: '', tenantUrl: services.url('Tenant API') }),
      bookingUrl: services.url('Booking API'), customerUrl: services.url('Customer API'), trainingUrl: services.url('Training API'),
      shoppingUrl: absent, invoicingUrl: absent, publicUrl: address,
    });
    const atItsHost: RequestListener = (req, res) => {
      const cookie = (req.headers.cookie ?? '').split('; ').find((c) => workspaces.has(c));
      req.headers.host = `${cookie ? workspaces.get(cookie) : FABIEN}.localhost`;
      app(req, res);
    };
    return {
      app: atItsHost,
      signedIn: (person) => {
        const { account, coaches } = PEOPLE[person];
        const cookie = signIn.sessionCookie({
          sub: account, preferred_username: person, name: person, given_name: person,
          ...rolesClaim(Object.fromEntries(coaches.map((business) => [business, ['coach']]))),
        });
        workspaces.set(cookie, elsewhere.get(person) ?? FABIEN);
        return cookie;
      },
    };
  });
});

AfterAll(async () => {
  await portal?.close();
  await services?.stop();
});

/** What does not answer in the scenario, and where it is asked. */
const ASKED = {
  'the sessions': ['pta-booking', 'Booking API', 'GET /sessions'],
  'where coaches coach': ['pta-booking', 'Booking API', 'GET /platform/instructors'],
  'who came': ['pta-booking', 'Booking API', 'PUT /sessions/{id}/bookings/{participant}/attendance'],
  'the clients': ['pta-customer', 'Customer API', 'GET /customers/{id}'],
  'the training profiles': ['pta-training', 'Training API', 'GET /customers/{customer}/anamnesis'],
  'the programmes': ['pta-training', 'Training API', 'GET /programs'],
  'templates': ['pta-training', 'Training API', 'POST /programs/{id}/copy'],
} as const;
const outOfOrder = new Set<string>();

async function noAnswer(what: string): Promise<void> {
  const [module, api, operation] = ASKED[what as keyof typeof ASKED];
  outOfOrder.add(module);
  await services.outOfOrder(module, api, operation);
}
/** Everything answers again. */
export async function answered(): Promise<void> {
  for (const module of outOfOrder) await services.inOrder(module);
  outOfOrder.clear();
}

Given(/^(the sessions|where coaches coach|the clients|the training profiles|the programmes) cannot be read$/, noAnswer);
Given(/^(who came) cannot be recorded any more$/, noAnswer);
Given(/^(templates) cannot be copied for now$/, noAnswer);

/** Julien fills in his training profile again on the business's site. */
Given('Julien sends new answers meanwhile', async () => {
  const no = Object.fromEntries(['HEART_OR_BLOOD_PRESSURE', 'CHEST_PAIN', 'DIZZINESS', 'CHRONIC_CONDITION', 'MEDICATION', 'BONE_OR_JOINT', 'SUPERVISED_ONLY']
    .map((question) => [question, false]));
  const answer = await fetch(`${services.url('Training API')}/customers/20000000-0000-0000-0000-000000000002/anamnesis`, {
    method: 'PUT',
    headers: { 'Content-Type': 'application/json', 'X-PTA-Tenant': FABIEN },
    body: JSON.stringify({ goals: ['WEIGHT_LOSS'], level: 'BEGINNER', sessionsPerWeek: 2, minutesPerSession: 30, equipment: [], conditions: [], screening: no, consent: true }),
  });
  if (!answer.ok) throw new Error(`Julien's answers were refused: ${answer.status} ${await answer.text()}`);
});

After(async () => {
  portal.forget();
  workspaces.clear();
  elsewhere.clear();
  await answered();
});
