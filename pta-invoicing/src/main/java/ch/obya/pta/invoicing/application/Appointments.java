package ch.obya.pta.invoicing.application;

import java.util.UUID;

import io.smallrye.mutiny.Uni;

/** Slots held in pta-booking for customers paying for a session. */
public interface Appointments {

    /**
     * Books the held slot, paid by the order: idempotent. Fails as {@link CustomerAccounts.Activation.Failed}, not
     * transient, when the slot is no longer there to book (the payment is to be refunded).
     */
    Uni<CustomerAccounts.Activation> confirm(UUID session, UUID customer, UUID order);

    /** Sets the held slot free (the checkout was abandoned): best effort, the hold expires anyway. */
    Uni<Void> release(UUID session, UUID customer);
}
