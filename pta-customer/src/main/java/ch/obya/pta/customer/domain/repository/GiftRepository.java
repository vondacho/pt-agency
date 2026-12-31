package ch.obya.pta.customer.domain.repository;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.function.UnaryOperator;

import io.smallrye.mutiny.Uni;

import ch.obya.pta.customer.domain.aggregate.Gift;

/** The current business's gifts. */
public interface GiftRepository {

    /** Null when the business has none of this id. */
    Uni<Gift> findOne(UUID id);

    /** Null when the business sent none with this token. */
    Uni<Gift> byToken(String tokenHash);

    /** Every gift, the latest first. */
    Uni<List<Gift>> all();

    /** Those a customer or someone working for the business offered, the latest first. */
    Uni<List<Gift>> givenBy(String giver);

    /** The one or those whose link this customer used, the latest first. */
    Uni<List<Gift>> usedBy(UUID customer);

    /** Those whose last e-mail left since. */
    Uni<Long> countSentSince(Instant from);

    Uni<Void> add(Gift gift);

    /**
     * Changes the gift: when it changed meanwhile, {@code change} applies again to what it became. Null when the
     * business has none of this id.
     */
    Uni<Gift> change(UUID id, UnaryOperator<Gift> change);

    Uni<Void> remove(UUID id);

    /** Forgets, for every business, the addresses no longer needed ({@link Gift#addressNeeded}); how many. */
    Uni<Integer> forgetAddresses(Instant now);

    /** Removes, for every business, those offered before {@code before} and never paid; how many. */
    Uni<Integer> removeUnpaid(Instant before);
}
