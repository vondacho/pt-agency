package ch.obya.pta.invoicing.application;

import java.util.UUID;

import io.smallrye.mutiny.Uni;

/** Programmes of exercises (pta-training): a customer's own copy of a template they bought. */
public interface Programmes {

    /** Makes the customer's copy of the template, assigned to them; the same order again: the same copy. */
    Uni<CustomerAccounts.Activation> assign(UUID customer, UUID template, UUID order);
}
