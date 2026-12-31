package ch.obya.pta.training.application;

import java.time.Instant;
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

    /**
     * Adds a version (its number the next one); fails with {@link VersionTaken} when it no longer is: another was added,
     * or all were erased, meanwhile.
     */
    Uni<Anamnesis> add(Anamnesis anamnesis);

    final class VersionTaken extends RuntimeException {
        public VersionTaken(Anamnesis anamnesis) {
            super("Version %d of %s is no longer the next one.".formatted(anamnesis.version(), anamnesis.customer()));
        }
    }

    /** Erases the customer's versions the client sent before; how many there were. */
    Uni<Long> eraseSentBefore(UUID customer, Instant before);

    /** Erases every version of the customer's; how many there were. */
    Uni<Long> erase(UUID customer);
}
