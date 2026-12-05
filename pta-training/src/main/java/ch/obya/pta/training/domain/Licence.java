package ch.obya.pta.training.domain;

import java.time.Instant;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * A business holding a pack it bought from another: the pack's exercises at the time (the seller's, used as they are),
 * for good, even once the pack is withdrawn.
 *
 * @param order the order it was paid with (pta-invoicing's)
 */
public record Licence(UUID pack, String seller, Map<String, String> title, Set<UUID> exercises, UUID order, Instant at) {

    public Licence {
        if (pack == null || seller == null || order == null) throw new IllegalArgumentException("A licence names its pack, seller and order.");
        exercises = exercises == null ? Set.of() : Set.copyOf(exercises);
        title = title == null ? Map.of() : Map.copyOf(title);
    }
}
