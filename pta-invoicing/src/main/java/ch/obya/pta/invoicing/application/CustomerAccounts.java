package ch.obya.pta.invoicing.application;

import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

import io.smallrye.mutiny.Uni;

/** Customers' subscriptions (pta-customer). */
public interface CustomerAccounts {

    /** The last day of a subscription to the article the purchase would overlap, if any. */
    Uni<Optional<LocalDate>> heldUntil(UUID customer, UUID article, LocalDate from);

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
