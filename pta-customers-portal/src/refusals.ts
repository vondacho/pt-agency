import { Problem, relay, ServiceError } from '@pta/portal-kit';

/**
 * What the site refuses, by code: the pages say it in the visitor's language (their dictionaries' {@code refusals}, which
 * have every code); in English here, for who calls the API. {@code {hours}}: a value sent along.
 */
export const REFUSALS = {
  // signing up
  NotLinked: 'Your account is not linked to a participant yet. Please contact the agency.',
  AlreadyLinked: 'Your account is already linked to a participant.',
  // an account closed
  AccountClosed: 'Your account here is closed. Open it again first.',
  ClosedByBusiness: 'The business closed your account: only the business can open it again.',
  NoEmail: 'Your account has no e-mail address.',
  EmailNotConfirmed: 'Please confirm your e-mail address first: follow the link we sent you.',
  NoName: 'Your account has no first and last name.',
  RecordTaken: 'Another account is linked to your participant record: please contact the agency.',
  SeveralRecords: 'Several participants have this e-mail address: please contact the agency.',
  DetailsMissing: 'Please give your birth date, your gender and your address (postcode, town, country).',
  BirthDatePast: 'The birth date must be in the past.',
  CheckDetails: 'Please check your details: the birth date, the phone number and the address.',
  // booking
  NoActiveSubscription: 'You have no active subscription valid for this session.',
  FreePassReserved: 'Your free session is reserved by another booking: cancel that one to use it here.',
  SessionChanged: 'This session has just changed. Please try again.',
  SessionGone: 'This session or booking no longer exists.',
  CancellationClosed: 'Cancellations close {hours} hours before the session.',
  CancellationsClosed: 'Cancellations are closed for this session.',
  // the shop
  AlreadyHeld: 'You already hold this subscription for these dates: choose a later start.',
  AlreadyBought: 'You have already bought this.',
  SoldOut: 'This is sold out.',
  TrialForNewcomers: 'The trial is for newcomers: you have already been a customer, or asked for it.',
  NotForThatDay: 'This subscription cannot be bought online for that date.',
  PaymentUnavailable: 'Online payment is temporarily unavailable. You can still request it.',
  PaymentGone: 'This payment does not exist.',
  AlreadyRequested: 'You have already requested this subscription.',
  NotRequestable: 'This subscription cannot be requested.',
  ProgrammeOnline: 'A programme is bought online.',
  ProductOnline: 'A product is bought online.',
  RequestGone: 'This request no longer exists.',
  RequestHandled: 'This request has already been handled by the agency.',
  // the profile
  ProfileMissing: 'Your participant profile was not found. Please contact the agency.',
  ContactMissing: 'Please give an e-mail address and a phone number.',
  CheckContact: 'Please check the e-mail address and the phone number.',
  AddressMissing: 'Please give a postcode, a town and a country.',
  BillingIncomplete: 'Please complete the billing address, or leave it empty.',
  NoComma: 'Addresses cannot contain commas.',
  CheckAddress: 'Please check the address.',
  CheckAnswers: 'Please check your answers.',
} as const;

export type Refusal = keyof typeof REFUSALS;

export function refused(status: number, code: Refusal, values?: Record<string, string | number>): Problem {
  const detail = Object.entries(values ?? {}).reduce((said, [name, value]) => said.replace(`{${name}}`, String(value)), REFUSALS[code] as string);
  return new Problem(status, detail, code, values);
}

/** A service's client error as the refusal {@code codes} gives for its status; anything else as {@link relay} does. */
export function relayed(failure: unknown, codes: (status: number) => Refusal | null | undefined, unavailable: string): Problem {
  const code = failure instanceof ServiceError && failure.status < 500 ? codes(failure.status) : undefined;
  return code ? refused((failure as ServiceError).status, code) : relay(failure, () => null, unavailable);
}

/** pta-invoicing or Stripe does not answer: nothing can be paid now. */
export function paymentUnavailable(failure: unknown, detail: string): Problem {
  const answer = relay(failure, () => null, detail);
  return answer.status === 502 ? new Problem(502, detail, 'PaymentUnavailable' satisfies Refusal) : answer;
}
