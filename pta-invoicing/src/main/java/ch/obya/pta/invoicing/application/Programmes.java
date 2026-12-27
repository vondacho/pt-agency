package ch.obya.pta.invoicing.application;

import java.util.UUID;

import io.smallrye.mutiny.Uni;

/** Programmes and packs of exercises (pta-training) customers buy: their own copy of a template, or access to a pack. */
public interface Programmes {

    /** Makes the customer's copy of the template, assigned to them; the same order again: the same copy. */
    Uni<CustomerAccounts.Activation> assign(UUID customer, UUID template, UUID order);

    /** Opens the pack of the business to the customer, for good: idempotent for a customer and pack. */
    Uni<CustomerAccounts.Activation> open(UUID customer, UUID pack, UUID order);
}
