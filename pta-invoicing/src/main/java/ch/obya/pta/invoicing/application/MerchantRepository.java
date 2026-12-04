package ch.obya.pta.invoicing.application;

import io.smallrye.mutiny.Uni;

import ch.obya.pta.invoicing.domain.Merchant;

/** The current business's merchant account (one per business). */
public interface MerchantRepository {

    /** {@code null} when the business has connected none. */
    Uni<Merchant> find();

    Uni<Merchant> save(Merchant merchant);

    /** The business a connected account belongs to, across businesses; {@code null} when none. */
    Uni<String> tenantOfAccount(String account);
}
