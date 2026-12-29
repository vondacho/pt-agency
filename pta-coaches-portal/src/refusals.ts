import { problem, type Problem, relayDetail, ServiceError } from '@pta/portal-kit';

/**
 * What is refused about invitations, gifts and the marketplace, by code: the pages say it in the coach's language (their
 * dictionaries' {@code refusals}, which have every code). The answer's own words, in English, are for who calls the API.
 */
export const REFUSED = [
  'InvalidAddress',
  // invitations (pta-customer's codes)
  'AlreadyClient', 'AddressNotInvitable', 'InvitationAlreadySent', 'InvitationLimitReached', 'InvitationNotSent', 'InvitationsUnavailable',
  'InvitationNotOpen', 'InvitationUnknown',
  // gifts (pta-customer's codes), and their payment
  'GiftMessageInvalid', 'GiftLimitReached', 'GiftNotOpen', 'GiftPaid', 'GiftBeingSent', 'GiftNotSent', 'GiftUnknown', 'NotGiftable',
  'GiftsUnavailable', 'NoPayment',
  // the marketplace
  'ExerciseNotShared',
] as const;

/** As {@link relayDetail}, with the service's code: also when it could not do it itself (an e-mail that did not leave). */
export function relayCoded(failure: unknown, unavailable: string): Problem {
  const answer = relayDetail(failure, unavailable);
  const code = failure instanceof ServiceError ? failure.code() : undefined;
  return code ? problem(answer.status, answer.detail, code) : answer;
}
