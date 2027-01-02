import { problem, type Problem } from '@pta/portal-kit';

/**
 * What is refused about the team, the sessions and a word to clients, by code: the page says it in the reader's language (its dictionaries' {@code refusals},
 * which have every code). The answer's own words, in English, are for who calls the API.
 */
export const REFUSED = {
  NameInvalid: [400, 'Please give their first and last name.'],
  InvalidAddress: [400, 'This is not a valid e-mail address.'],
  RoleMissing: [400, 'Please choose at least one role.'],
  AlreadyInTeam: [409, 'This person is in the team already.'],
  AccountUnconfirmed: [409, 'This address was never confirmed by who registered it.'],
  // pta-booking's codes
  AccountTaken: [409, 'This person is another instructor here already.'],
  InstructorHasAccount: [409, 'This instructor has access already.'],
  TooManyWaiting: [429, 'Too many people have not accepted their invitation yet.'],
  OwnerStays: [403, 'An owner cannot be changed here.'],
  NotInTeam: [404, 'This person is not in the team.'],
  NotWaiting: [409, 'This person has accepted already.'],
  DemoBusiness: [409, 'This is a demonstration business: it writes to nobody.'],
  TeamNotSetUp: [503, 'The team cannot be managed here yet.'],
  TeamUnavailable: [502, 'The team is temporarily unavailable.'],
  // not a 403, which the page words itself
  OperatorOnly: [409, "Only the platform's operator can do this for this person."],
  NoSecondFactor: [409, 'There is no second factor to reset.'],
  AccountsUnavailable: [502, 'The accounts are temporarily unavailable.'],
  // pta-booking's, about the word to the clients of a session
  WordInvalid: [400, 'The word to the clients is too long, or holds a link.'],
  // and about a personal training its client is paying for
  BeingPaid: [409, 'The client is paying for it: it can be changed once it is paid.'],
  NotFinished: [502, 'This was not finished: please try again.'],
} as const satisfies Record<string, readonly [number, string]>;

export function refused(code: keyof typeof REFUSED): Problem {
  const [status, detail] = REFUSED[code];
  return problem(status, detail, code);
}
