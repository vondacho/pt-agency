package ch.obya.pta.training.application;

import java.util.List;
import java.util.UUID;

import io.smallrye.mutiny.Uni;

import ch.obya.pta.training.domain.Pack;

/** The current business's packs. */
public interface PackRepository {

    Uni<List<Pack>> all();

    /** {@code null} when unknown in this business. */
    Uni<Pack> findOne(UUID id);

    Uni<Pack> save(Pack pack);

    Uni<Boolean> remove(UUID id);
}
