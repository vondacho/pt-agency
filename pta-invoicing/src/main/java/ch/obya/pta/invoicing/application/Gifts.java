package ch.obya.pta.invoicing.application;

import java.util.UUID;

import io.smallrye.mutiny.Uni;

/** The gifts (pta-customer's): subscriptions and passes offered to an e-mail address, whose link leaves once paid. */
public interface Gifts {

    /**
     * @param giver    who offers it: a customer's id, or a coach's or a staff member's account
     * @param customer whether the giver is a customer
     * @param free     the owner's: nothing to pay
     * @param unpaid   whether it waits for its payment
     * @param payment  the order it was paid with, null while it was not
     */
    record Gift(UUID id, UUID article, String giver, boolean customer, boolean free, boolean unpaid, String payment) {
        /** Whom its orders are of. */
        public UUID payer() {
            return customer ? UUID.fromString(giver) : ch.obya.pta.invoicing.domain.Order.accountAsCustomer(giver);
        }
    }

    /** The gift; fails with {@code UnknownGift} when there is none. */
    Uni<Gift> gift(UUID id);

    /** Tells it was paid with the order, for its link to leave: idempotent. A permanent failure: it can't be given any more. */
    Uni<CustomerAccounts.Activation> paid(UUID id, UUID order);

    /** Its link no longer works: idempotent. Fails with {@code GiftNotRefundable} once it was used or has expired. */
    Uni<Void> cancel(UUID id);
}
