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
     * Opens a hosted checkout for the order, charged on its merchant account ({@link Order#merchantAccount()}: a
     * connected account, or the platform's own when none) with its application fee if any. {@code email} pre-fills the customer's address, if known; the checkout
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

    /** @param account the connected account the checkout was opened on; {@code null}: the platform's own */
    Uni<Outcome> outcomeOf(String session, String account);

    /** Gives back the whole payment of the order's checkout: idempotent for an order. */
    Uni<Void> refund(Order order);

    /** What the provider tells about a business's connected account. */
    record AccountState(String account, boolean chargesEnabled, boolean detailsSubmitted, boolean payoutsEnabled) {
    }

    /**
     * Creates the business's connected account (a Standard account: the business's own, with its own dashboard),
     * once for the business ({@code business}, its slug, makes a retry return the same one).
     *
     * @param country the business's country (ISO 3166 alpha-2), or the provider's default when null
     */
    Uni<String> createAccount(String business, String email, String country);

    /** A one-time link to the provider's onboarding of the account: back at {@code returnUrl}, or {@code refreshUrl} when expired. */
    Uni<String> onboardingLink(String account, String refreshUrl, String returnUrl);

    Uni<AccountState> account(String account);

    /** A notification of the provider. */
    sealed interface Event permits Notification, AccountUpdated {
    }

    /** About a checkout. */
    record Notification(String eventId, String session, String order, Outcome outcome) implements Event {
    }

    /** About a connected account (Connect). */
    record AccountUpdated(String eventId, AccountState state) implements Event {
    }

    /**
     * Verifies and reads a notification (signed for the platform's endpoint or its Connect endpoint); {@code null} for
     * events of no interest. Fails with {@code InvalidNotification} when the signature does not match.
     */
    Event parse(String payload, String signature);
}
