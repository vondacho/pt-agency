package ch.obya.pta.customer.domain.util;


import ch.obya.pta.common.domain.util.Problem;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.experimental.Accessors;

@Getter
@Accessors(fluent = true)
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public enum CustomerProblem implements Problem {

    NoCustomer("Customer %s does not exist."),
    BirthDateInvalid("Birth date %s is not valid and cannot be in the future."),
    EmailAddressInvalid("Email address %s is not valid and should match %s."),
    PhoneNumberInvalid("Phone number %s is not valid and should match %s or %s."),
    SubscriptionWithoutCredit("Subscription %s does not have credits."),
    SubscriptionOverlapsExisting("Subscription %s overlaps existing subscription %s."),
    AccountClosed("This account is closed."),
    ClosedByBusiness("The business closed this account: only the business opens it again."),
    AccountErased("Who this account was is erased: nobody is known by it any more."),
    AccountNotClosed("This account is open: it is to be closed first."),
    ClosingUnderWay("This account is still being closed: try again in a few minutes."),
    AlreadyExisting("Customer (%s,%s,%s,%s) already exists."),
    RequestAlreadyPending("A request for article %s is already pending."),
    RequestNotPending("Subscription request %s is %s, not pending."),
    RequestOfOtherArticle("Subscription request %s is for article %s, not %s."),
    UnknownArticle("Article %s is not in the catalogue."),
    TrialForNewcomers("%s is for newcomers, to try: you have already been a customer."),
    NotASession("%s is not a session: a free pass is for one session."),
    FreePassAlreadyHeld("This customer still has an unused free pass for this session."),
    InvitationLimitInvalid("Yearly invitations are between 1 and %s."),
    InvitationsUnavailable("Invitations are not possible: %s."),
    InvitationUnknown("There is no such invitation."),
    InvitationNotOpen("This invitation is no longer open: %s."),
    InvitationForNewClients("The invitation is for a new client."),
    InvitationAlreadySent("An invitation was just sent to this address."),
    AlreadyClient("This address belongs to a client already."),
    AddressNotInvitable("This address can't be invited."),
    ClientsMayNotInvite("Clients of this business do not send invitations."),
    InvitationLimitReached("No invitation left: %s."),
    SessionNotOffered("This session is not offered with an invitation."),
    EmailNotSent("The e-mail could not be sent."),
    InvitationNotSent("The invitation could not be sent: try again later."),
    GiftsUnavailable("Gifts are not possible: %s."),
    GiftUnknown("There is no such gift."),
    GiftNotOpen("This gift is no longer open: %s."),
    GiftPaid("This gift is paid: the owner can cancel and refund it while it is not used."),
    NotGiftable("%s can't be offered: only a subscription or a pass on sale can."),
    GiftMessageInvalid("The message is not valid: %s."),
    GiftLimitReached("No more gifts for now: %s."),
    GiftBeingSent("The gift is being sent: try again in a minute."),
    GiftNotSent("The gift could not be sent: try again later."),
    RewardInvalid("This reward is not possible: %s."),
    RewardUnknown("There is no such reward."),
    RewardNotOpen("This reward is no longer open: %s."),
    LanguageUnknown("The platform does not speak %s."),
    ServiceUnavailable("Service %s is unavailable: %s");

    private final String text;
}
