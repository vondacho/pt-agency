import { log, Problem, problem, ServiceError } from '@pta/portal-kit';

/**
 * What the console refuses, by code: the page says it in the operator's language (its dictionaries' {@code refusals},
 * which have every code). The answer's own words, in English, are for who calls the API.
 */
export const REFUSED = {
  SlugInvalid: [400, "A business's id is its slug: lower-case letters, digits and dashes."],
  SlugTaken: [409, 'Another business has this slug already.'],
  NameMissing: [400, 'The business needs a name.'],
  LanguagesInvalid: [400, 'The portals need some of the languages they speak, the default one among them.'],
  BusinessUnknown: [404, 'There is no such business.'],
  InvalidAddress: [400, 'This is not a valid e-mail address.'],
  AccountUnconfirmed: [409, 'This address was never confirmed by who registered it.'],
  AlreadyOwner: [409, 'This person is an owner of the business already.'],
  LastOwner: [409, 'A business keeps one owner at least.'],
  NotAnOwner: [404, 'This person is not an owner of the business.'],
  NotInBusiness: [404, 'This person does not work for the business.'],
  NoSecondFactor: [409, 'There is no second factor to reset.'],
  NotWaiting: [409, 'This person has accepted already.'],
  InvitationNotSent: [502, 'The invitation did not leave.'],
  FileNameInvalid: [400, 'A brand file is named in lower case, e.g. logo.svg, banner-1.jpg, favicon.png, theme.css, messages.json.'],
  FileEmpty: [400, 'The file is empty.'],
  FileTooLarge: [413, 'A brand file is 10 MB at most.'],
  FileUnknown: [404, 'There is no such file.'],
  PeriodInvalid: [400, 'The period ends before it starts.'],
  // pta-tenant's codes
  HostTaken: [409, 'An address is another business\'s already.'],
  HostInvalid: [400, 'An address is not a host name.'],
  CurrencyInvalid: [400, 'The currency is not an ISO code.'],
  PictureInvalid: [400, 'The file is not the picture its name says.'],
  WordingInvalid: [400, 'messages.json is not a JSON object.'],
  RegistryUnavailable: [502, 'The registry of businesses is temporarily unavailable.'],
  SignInUnavailable: [502, 'The sign-in service is temporarily unavailable.'],
  PaymentsUnavailable: [502, 'The payments are temporarily unavailable.'],
} as const satisfies Record<string, readonly [number, string]>;

export type Refusal = keyof typeof REFUSED;

export function refused(code: Refusal, values?: Record<string, string | number>): Problem {
  const [status, detail] = REFUSED[code];
  return new Problem(status, detail, code, values);
}

/**
 * What a service refused, by its code when the console knows it, else in the service's own words; anything else means
 * the service is unavailable. For a {@code catch}.
 *
 * @param unknown what a 404 means
 */
export const relayed = (unavailable: Refusal, unknown: Refusal = 'BusinessUnknown') => (failure: unknown): never => {
  if (failure instanceof Problem) throw failure;
  if (failure instanceof ServiceError && failure.status < 500) {
    const code = failure.code();
    if (code && Object.hasOwn(REFUSED, code)) {
      throw refused(code as Refusal, (failure.body as { values?: Record<string, string> } | null)?.values);
    }
    if (failure.status === 404) throw refused(unknown);
    throw problem(failure.status, failure.detail() ?? 'The request is not valid.');
  }
  log.warn(`${REFUSED[unavailable][1]} ${String(failure)}`);
  throw refused(unavailable);
};
