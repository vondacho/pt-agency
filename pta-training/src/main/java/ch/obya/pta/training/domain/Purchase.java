package ch.obya.pta.training.domain;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * A customer holding a pack of the business they bought in its shop: the pack's exercises at the time, for good, even
 * once the pack changes or is withdrawn.
 *
 * @param order the order it was paid with (pta-invoicing's)
 */
public record Purchase(UUID customer, UUID pack, Map<String, String> title, Map<String, String> description,
                       List<UUID> exercises, UUID order, Instant at) {

    public Purchase {
        if (customer == null || pack == null || order == null) throw new IllegalArgumentException("A pack sold names its customer, pack and order.");
        exercises = exercises == null ? List.of() : List.copyOf(exercises);
        title = title == null ? Map.of() : Map.copyOf(title);
        description = description == null ? Map.of() : Map.copyOf(description);
    }
}
