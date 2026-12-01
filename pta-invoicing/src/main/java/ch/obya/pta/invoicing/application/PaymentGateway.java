package ch.obya.pta.invoicing.application;

import java.time.Instant;

import io.smallrye.mutiny.Uni;

import ch.obya.pta.invoicing.domain.Order;

/** The payment provider: a hosted checkout, and its notifications. */
public interface PaymentGateway {

    /** Whether online payment is configured. */
    boolean available();

    record Checkout(String session, String url) {
    }

    /**
     * Opens a hosted checkout for the order. {@code email} pre-fills the customer's address, if known; the checkout
     * speaks {@code language} (fr, en, de, es, pt), or the provider's choice when null; {@code description} tells what
     * is bought, in that language. The payment methods offered are those enabled on the provider's account.
     * Fails with {@code PaymentUnavailable} when not configured, {@code ServiceUnavailable} when the provider fails.
     */
    Uni<Checkout> createCheckout(Order order, String email, String language, String description, String successUrl,
                                 String cancelUrl, Instant expiresAt);

    /** Outcome of a checkout, as told by the provider. */
    enum Outcome {
        OPEN, PAID, EXPIRED, FAILED
    }

    Uni<Outcome> outcomeOf(String session);

    /** Gives back the whole payment of the order's checkout: idempotent for an order. */
    Uni<Void> refund(Order order);

    /** A notification of the provider about a checkout. */
    record Notification(String eventId, String session, String order, Outcome outcome) {
    }

    /**
     * Verifies and reads a notification; {@code null} for events not about a checkout's outcome.
     * Fails with {@code InvalidNotification} when the signature does not match.
     */
    Notification parse(String payload, String signature);
}
