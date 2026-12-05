package ch.obya.pta.training.application;

import java.util.List;
import java.util.UUID;

import io.smallrye.mutiny.Uni;

import ch.obya.pta.training.domain.Anamnesis;

/** The anamneses of the current business's customers, every version kept. */
public interface AnamnesisRepository {

    /** The customer's latest version; {@code null} when none. */
    Uni<Anamnesis> current(UUID customer);

    /** Every version, the latest first. */
    Uni<List<Anamnesis>> history(UUID customer);

    /** The latest version of each customer whose latest version is not reviewed, the oldest first. */
    Uni<List<Anamnesis>> toReview();

    /** Adds a version (its number the next one). */
    Uni<Anamnesis> add(Anamnesis anamnesis);

    /** Erases every version of the customer's; how many there were. */
    Uni<Long> erase(UUID customer);
}
