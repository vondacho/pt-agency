package ch.obya.pta.training.domain;

import java.time.Instant;
import java.util.UUID;

/**
 * A business's library holding an exercise another business shares: used as it is ({@link Kind#USE}, the exercise
 * stays the owner's, their changes reach it) or copied as its own ({@link Kind#COPY}, the copy credits its source).
 *
 * @param exercise the exercise in the library: the owner's for a use, the copy for a copy
 * @param owner    the business that shared it
 * @param source   the owner's exercise
 */
public record Adoption(UUID exercise, String owner, Kind kind, UUID source, Instant at) {

    public enum Kind {USE, COPY}

    public Adoption {
        if (exercise == null || source == null || owner == null || kind == null) {
            throw new IllegalArgumentException("An adoption names its exercise, its source and its owner.");
        }
    }
}
