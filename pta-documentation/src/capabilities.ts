/** What the platform can do, and the features that tell it: a file, or a folder for all those in it. */
export interface Capability { title: string; about: string; features: string[] }

const service = (module: string) => `pta-${module}/src/test/resources`;

export const CAPABILITIES: Capability[] = [
  {
    title: 'Becoming a client',
    about: 'Someone new signs up, with or without an invitation, tells who they are, and tries the business.',
    features: [
      'pta-customers-portal/features/signing-up',
      `${service('customer')}/features/passes/trial.feature`,
    ],
  },
  {
    title: 'Booking a session or a training',
    about: 'Clients take a seat in a class, or a time of a coach, with a pass or by paying; they wait for a seat, or cancel.',
    features: [
      'pta-customers-portal/features/planning',
      `${service('booking')}/features/booking/book-with-a-pass.feature`,
      `${service('booking')}/book-session.feature`,
      `${service('booking')}/features/booking/nothing-is-forgotten.feature`,
      `${service('invoicing')}/features/payments/session.feature`,
      'pta-journeys/features/book-and-pay.feature',
      'pta-journeys/features/book-trainings.feature',
    ],
  },
  {
    title: 'Changing or cancelling a session',
    about: 'The business moves or cancels what it had planned. Clients get back what they paid, and are told.',
    features: [
      'pta-backoffice-portal/features/planning',
      `${service('booking')}/features/planning`,
      `${service('booking')}/features/booking/clients-are-told.feature`,
      `${service('customer')}/features/sessions`,
      'pta-journeys/features/cancel-a-session.feature',
    ],
  },
  {
    title: 'Passes and subscriptions',
    about: 'What a pass opens, what it pays for, and how a client gets one: bought, asked for at the desk, or given.',
    features: [
      'pta-customers-portal/features/shop',
      `${service('customer')}/features/passes/use-a-pass.feature`,
      `${service('customer')}/features/passes/free-pass.feature`,
      `${service('shopping')}/features/catalogue/passes.feature`,
    ],
  },
  {
    title: 'The shop',
    about: 'What a business sells: passes, products to collect at the studio, files and videos, and what it offers to other businesses.',
    features: [
      `${service('shopping')}/features/catalogue/on-sale.feature`,
      `${service('shopping')}/features/catalogue/names.feature`,
      `${service('shopping')}/features/catalogue/products.feature`,
      `${service('shopping')}/features/catalogue/digital-products.feature`,
      `${service('shopping')}/features/catalogue/offers.feature`,
      `${service('invoicing')}/features/payments/buying.feature`,
      `${service('invoicing')}/features/payments/products.feature`,
      'pta-customers-portal/features/space/my-purchases.feature',
    ],
  },
  {
    title: 'Payments',
    about: 'Clients pay online, on the business’s own account; the business sees what came in and what was given back.',
    features: [
      `${service('invoicing')}/features/payments/online.feature`,
      `${service('invoicing')}/features/payments/businesses.feature`,
      `${service('invoicing')}/features/payments/received.feature`,
      'pta-backoffice-portal/features/payments',
    ],
  },
  {
    title: 'Invitations, gifts and rewards',
    about: 'Clients and coaches bring friends and offer passes; the business thanks those who bring someone new.',
    features: [
      'pta-customers-portal/features/friends',
      'pta-coaches-portal/features/friends',
      `${service('customer')}/features/newcomers`,
      `${service('customer')}/features/gifts`,
      `${service('invoicing')}/features/payments/gifts.feature`,
      'pta-journeys/features/invite-a-friend.feature',
    ],
  },
  {
    title: 'The client’s space and account',
    about: 'What a client finds in their own space, and what happens when they leave, and later when they are forgotten.',
    features: [
      'pta-customers-portal/features/space/my-space.feature',
      'pta-customers-portal/features/space/my-data.feature',
      'pta-customers-portal/features/space/close-my-account.feature',
      'pta-backoffice-portal/features/clients',
      `${service('customer')}/features/accounts`,
      `${service('booking')}/features/booking/close-an-account.feature`,
      `${service('booking')}/features/booking/erase-a-former-client.feature`,
      'pta-journeys/features/leave-and-come-back.feature',
    ],
  },
  {
    title: 'The coach’s day',
    about: 'Coaches see whom they expect, tell who came, say when they are free, and report what is broken.',
    features: ['pta-coaches-portal/features/agenda', 'pta-coaches-portal/features/availability'],
  },
  {
    title: 'Following a client’s training',
    about: 'The client tells their goals and their health; the coach reviews them and builds a programme.',
    features: [
      'pta-customers-portal/features/training',
      'pta-coaches-portal/features/clients',
      `${service('training')}/features/clients`,
    ],
  },
  {
    title: 'Exercises and their marketplace',
    about: 'Each business writes its exercises, shares them with others, and sells them in packs.',
    features: [
      'pta-coaches-portal/features/library',
      `${service('training')}/features/library`,
      `${service('training')}/features/marketplace`,
    ],
  },
  {
    title: 'The team',
    about: 'The owner says who coaches and who runs the back office; people come, and leave.',
    features: [
      'pta-backoffice-portal/features/team',
      'pta-backoffice-portal/features/header',
      `${service('booking')}/features/team`,
      `${service('customer')}/features/team`,
    ],
  },
  {
    title: 'Businesses on the platform',
    about: 'The operator registers the businesses, their brand and their owners, and sees what the platform earns.',
    features: [
      'pta-admin-portal/features/businesses',
      'pta-admin-portal/features/fees',
      `${service('tenant')}/features/registry`,
      'pta-journeys/features/open-a-studio.feature',
    ],
  },
  {
    title: 'Who may see and do what',
    about: 'Each portal opens to those it is for, and its pages and services cannot be used by anybody else.',
    features: [
      'pta-journeys/features/second-factor.feature',
      'pta-admin-portal/features/access.feature',
      'pta-coaches-portal/features/access.feature',
      'pta-customers-portal/features/pages',
      'pta-backoffice-portal/features/pages',
      'pta-coaches-portal/features/pages',
      'pta-admin-portal/features/pages',
      `${service('invoicing')}/callers`,
      `${service('tenant')}/callers`,
      `${service('training')}/callers`,
    ],
  },
  {
    title: 'Running the platform',
    about: 'The operator is told when something fails. And what the platform does is shown and written by its own tests.',
    features: ['pta-watch/features', 'pta-journeys/presentation/features', 'pta-documentation/features'],
  },
];

/** Where a feature happens, by the module that tells it. */
export const PLACES: Record<string, string> = {
  'pta-customers-portal': 'The site',
  'pta-backoffice-portal': 'The back office',
  'pta-coaches-portal': 'The coach’s workspace',
  'pta-admin-portal': 'The platform’s console',
  'pta-journeys': 'From one end to the other',
  'pta-booking': 'Service: bookings',
  'pta-customer': 'Service: clients',
  'pta-shopping': 'Service: shop',
  'pta-invoicing': 'Service: payments',
  'pta-training': 'Service: training',
  'pta-tenant': 'Service: businesses',
  'pta-watch': 'The watcher',
  'pta-documentation': 'The documentation',
};
