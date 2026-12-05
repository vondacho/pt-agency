package ch.obya.pta.training.application;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

import io.smallrye.mutiny.Uni;

import ch.obya.pta.training.domain.Shared;

/** Exercises across businesses: what they share, and what another business uses of theirs. */
public interface MarketplaceRepository {

    /** The exercises shared by every business but {@code except}, by name. */
    Uni<List<Shared>> shared(ExerciseRepository.Search search, String except);

    /** The exercise if it is shared (by a business but {@code except}); {@code null} otherwise. */
    Uni<Shared> sharedOne(UUID id, String except);

    /** These exercises of other businesses (used: whether still shared or not), those that still exist. */
    Uni<List<Shared>> of(Collection<UUID> ids, ExerciseRepository.Search search);

    /** The packs published by every business but {@code except}, with their seller. */
    Uni<List<Offered>> publishedPacks(String except);

    /** A pack of any business, with its seller; {@code null} when unknown. */
    Uni<Offered> pack(UUID id);

    record Offered(ch.obya.pta.training.domain.Pack pack, String seller) {
    }

    /** A picture of an exercise of the business {@code owner}; {@code null} when unknown. */
    Uni<PictureStore.Content> picture(String owner, UUID exercise, String name);
}
