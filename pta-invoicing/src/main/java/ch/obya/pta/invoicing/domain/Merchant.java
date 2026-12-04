package ch.obya.pta.invoicing.domain;

import java.time.Instant;

/**
 * A business as a merchant: its own Stripe account, connected to the platform's (Stripe Connect, a Standard account),
 * on which its customers' payments are charged directly: the business is the merchant of record, the money is its.
 * The account takes payments once Stripe has what it needs ({@code chargesEnabled}).
 *
 * @param account          Stripe's id of the connected account, {@code acct_...}
 * @param detailsSubmitted the business went through Stripe's onboarding
 * @param payoutsEnabled   Stripe pays out to the business's bank account
 */
public record Merchant(String account, boolean chargesEnabled, boolean detailsSubmitted, boolean payoutsEnabled,
                       Instant updatedAt) {

    public Merchant {
        if (account == null || !account.startsWith("acct_")) {
            throw new IllegalArgumentException("Not a Stripe account: " + account);
        }
    }

    /** Just created at Stripe: nothing told yet. */
    public static Merchant connected(String account) {
        return new Merchant(account, false, false, false, Instant.now());
    }

    /** As Stripe now tells the account is. */
    public Merchant with(boolean chargesEnabled, boolean detailsSubmitted, boolean payoutsEnabled) {
        return new Merchant(account, chargesEnabled, detailsSubmitted, payoutsEnabled, Instant.now());
    }
}
