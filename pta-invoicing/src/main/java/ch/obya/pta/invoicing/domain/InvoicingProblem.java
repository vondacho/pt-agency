package ch.obya.pta.invoicing.domain;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.experimental.Accessors;

import ch.obya.pta.common.domain.util.Problem;

@Getter
@Accessors(fluent = true)
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public enum InvoicingProblem implements Problem {

    NoOrder("Order %s does not exist."),
    AmountInvalid("Order amount %s must be positive."),
    UnknownArticle("Article %s does not exist."),
    NotForSale("Article %s cannot be bought online: %s."),
    SoldOut("%s is sold out."),
    NothingToCollect("Order %s has nothing to collect at the studio."),
    AlreadyBought("You already have %s: open it in your account."),
    StartDateInvalid("The start date %s must be between today and %s."),
    AccountClosed("This account is closed: nothing can be bought with it."),
    AlreadyHeld("You already hold %s until %s: choose a start after that day."),
    TrialForNewcomers("%s is for newcomers, to try: you have already been a customer."),
    IllegalTransition("Order %s is %s: it cannot become %s."),
    PaymentUnavailable("Online payment is not available."),
    PaymentsNotConnected("Online payments are not set up yet: %s"),
    OwnAccount("Payments of %s go to the platform's own Stripe account: there is nothing to connect."),
    DemoBusiness("%s is a demo business: it takes no online payment."),
    InvalidNotification("The payment notification is not valid: %s"),
    ServiceUnavailable("Service %s is unavailable: %s"),
    UnknownPack("Pack %s does not exist."),
    PackNotOffered("Pack %s is not offered: %s."),
    NotForBusinesses("%s is not offered to other businesses: %s."),
    BusinessHolds("%s already bought %s: open it from the marketplace."),
    PackHeld("%s already holds pack %s."),
    UnknownGift("Gift %s does not exist."),
    GiftNotPayable("This gift cannot be paid for: %s."),
    GiftNotRefundable("This gift was used or has expired: it cannot be refunded."),
    ConcurrentModification("Order %s was changed meanwhile: try again.");

    private final String text;
}
