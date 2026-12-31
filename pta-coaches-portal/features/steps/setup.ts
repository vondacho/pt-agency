import type { RequestListener } from 'node:http';
import { After, AfterAll, BeforeAll, Given, setDefaultTimeout } from '@cucumber/cucumber';
import { MAP_HOST, Portal, ServicesPlayed } from '@pta/acceptance';
import '@pta/acceptance/protected-pages';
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

/** The owner of this business took their role away, whatever pta-booking still says. */
const left = new Map<string, string>();
Given("Lucia Núñez took away Léa's role as a coach, though her instructor still names her", () => { left.set('Léa', LUCIA); });

BeforeAll(async () => {
  services = await ServicesPlayed.start('pta-booking', 'pta-customer', 'pta-training', 'pta-tenant', 'pta-shopping', 'pta-invoicing');
  portal = await Portal.open((address) => {
    const { app, signIn } = createApp({
      ...testConfig(services.url('Tenant API'), { tenant: '', tenantUrl: services.url('Tenant API') }),
      bookingUrl: services.url('Booking API'), customerUrl: services.url('Customer API'), trainingUrl: services.url('Training API'),
      shoppingUrl: services.url('Shopping API'), invoicingUrl: services.url('Invoicing API'), publicUrl: address,
      map: { tiles: `http://${MAP_HOST}/{z}/{x}/{y}`, attribution: '', countries: ['CH', 'LI'] },
    });
    const atItsHost: RequestListener = (req, res) => {
      // the services' examples name the pictures, but have no image
      if (req.method === 'GET' && /^\/api\/.*\/pictures\//.test(req.url ?? '')) {
        res.setHeader('Content-Type', 'image/svg+xml');
        res.end('<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 4 3"><path fill="#7a9" d="M0 0h4v3H0z"/></svg>');
        return;
      }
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
          ...rolesClaim(Object.fromEntries(coaches.filter((business) => left.get(person) !== business).map((business) => [business, ['coach']]))),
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
  'the library': ['pta-training', 'Training API', 'GET /exercises'],
  'the marketplace': ['pta-training', 'Training API', 'GET /marketplace'],
  'the invitations': ['pta-customer', 'Customer API', 'GET /invitations'],
  'the payments': ['pta-invoicing', 'Invoicing API', 'GET /checkouts/availability'],
  'the shop': ['pta-shopping', 'Shopping API', 'GET /articles'],
  'templates': ['pta-training', 'Training API', 'POST /programs/{id}/copy'],
} as const;
const outOfOrder = new Set<string>();

async function noAnswer(what: string): Promise<void> {
  const [module, api, operation] = ASKED[what as keyof typeof ASKED];
  outOfOrder.add(module);
  await services.outOfOrder(module, api, operation);
}
let libraryChanged = false;
/** To say when a scenario may add something to the library: it is taken out after it. */
export const theLibraryChanges = () => { libraryChanged = true; };
/** Everything answers again. */
export async function answered(): Promise<void> {
  for (const module of outOfOrder) await services.inOrder(module);
  outOfOrder.clear();
}

Given(/^(the sessions|where coaches coach|the clients|the training profiles|the programmes|the library|the marketplace|the invitations) cannot be read$/, noAnswer);
Given(/^(the payments|the shop) do(?:es)? not answer$/, noAnswer);
Given(/^(who came) cannot be recorded any more$/, noAnswer);
Given(/^(templates) cannot be copied for now$/, noAnswer);

/** Their browser is in this language, not in English: to say before they do anything. */
export const speaks = (person: string, language: string) => portal.speaks(person, language);

/** What happens outside the portal, straight at a service, in Fabien Gérard's business. */
export async function meanwhile(api: string, method: string, path: string, body?: unknown): Promise<any> {
  const answer = await fetch(`${services.url(api)}${path}`, {
    method, headers: { 'Content-Type': 'application/json', 'X-PTA-Tenant': FABIEN }, body: body === undefined ? undefined : JSON.stringify(body),
  });
  if (!answer.ok) throw new Error(`${method} ${path}: ${answer.status} ${await answer.text()}`);
  return answer.status === 204 ? undefined : answer.json();
}

/** Julien fills in his training profile again on the business's site. */
Given('Julien sends new answers meanwhile', async () => {
  const no = Object.fromEntries(['HEART_OR_BLOOD_PRESSURE', 'CHEST_PAIN', 'DIZZINESS', 'CHRONIC_CONDITION', 'MEDICATION', 'BONE_OR_JOINT', 'SUPERVISED_ONLY']
    .map((question) => [question, false]));
  await meanwhile('Training API', 'PUT', '/customers/20000000-0000-0000-0000-000000000002/anamnesis',
    { goals: ['WEIGHT_LOSS'], level: 'BEGINNER', sessionsPerWeek: 2, minutesPerSession: 30, equipment: [], conditions: [], screening: no, consent: true });
});

let closed = false;
Given('Alice closed her account', async () => {
  closed = true;
  await meanwhile('Customer API', 'POST', '/customers/20000000-0000-0000-0000-00000000000a/closure', { by: 'CLIENT' });
});
After(async () => {
  if (closed) await meanwhile('Customer API', 'DELETE', '/customers/20000000-0000-0000-0000-00000000000a/closure?by=OWNER');
  closed = false;
});

After(async () => {
  portal.forget();
  workspaces.clear();
  elsewhere.clear();
  left.clear();
  await answered();
  // the library as it was: the examples remember what was added to it
  if (libraryChanged) await meanwhile('Training API', 'DELETE', '/exercises/70000000-0000-0000-0000-000000000051');
  libraryChanged = false;
});
