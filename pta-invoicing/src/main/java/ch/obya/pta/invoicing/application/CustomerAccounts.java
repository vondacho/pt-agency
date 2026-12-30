package ch.obya.pta.invoicing.application;

import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

import io.smallrye.mutiny.Uni;

/** Customers' subscriptions (pta-customer). */
public interface CustomerAccounts {

    /**
     * Whether the customer may buy the article from {@code from}.
     *
     * @param heldUntil  the last day of a subscription to the article the purchase would overlap
     * @param trialTaken the article is the business's trial, and the customer has already been its customer
     */
    record Eligibility(boolean possible, LocalDate heldUntil, boolean trialTaken) {
    }

    Uni<Eligibility> eligibility(UUID customer, UUID article, LocalDate from);

    /**
     * Fails with {@code InvoicingProblem.AccountClosed} when the customer's account is closed: nothing is sold to them.
     * Lets them pay when pta-customer does not say.
     */
    Uni<Void> open(UUID customer);

    /** The customer's email address, if known. */
    Uni<Optional<String>> email(UUID customer);

    /** Outcome of recording a purchase. */
    sealed interface Activation {
        record Done() implements Activation {
        }

        /** @param transientFailure whether trying again later may succeed */
        record Failed(String error, boolean transientFailure) implements Activation {
        }
    }

    /** Records the subscription bought with the order: idempotent for an order. */
    Uni<Activation> purchase(UUID customer, UUID article, LocalDate from, UUID order);
}
