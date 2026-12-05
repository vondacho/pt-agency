package ch.obya.pta.invoicing.application;

import java.math.BigDecimal;
import java.util.Map;
import java.util.UUID;

import io.smallrye.mutiny.Uni;

/** Packs of exercises sold between businesses, and the licences they grant (pta-training). */
public interface Licences {

    /** A pack as its seller offers it: its price in the seller's currency. */
    record Pack(UUID id, String seller, Map<String, String> title, BigDecimal price, String currency, String status) {
        public boolean published() {
            return "PUBLISHED".equals(status);
        }

        public String titleIn(String lang) {
            if (title == null || title.isEmpty()) return id.toString();
            return title.getOrDefault(lang, title.getOrDefault("en", title.values().iterator().next()));
        }
    }

    /** Fails with {@code UnknownPack}, or {@code ServiceUnavailable}. */
    Uni<Pack> pack(UUID id);

    /** Whether the business {@code buyer} holds the pack already. */
    Uni<Boolean> holds(String buyer, UUID pack);

    /** Grants the business {@code buyer} the pack paid with {@code order}: idempotent for a pack. */
    Uni<CustomerAccounts.Activation> grant(String buyer, UUID pack, UUID order);
}
