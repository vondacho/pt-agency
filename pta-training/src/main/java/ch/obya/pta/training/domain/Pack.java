package ch.obya.pta.training.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * A pack a business sells to other businesses: some of its exercises for sale, at a price in its currency. A business
 * that buys it holds a {@link Licence}: it uses those exercises as they are (the seller's, read only; their changes
 * reach it).
 * <p>
 * DRAFT (the seller's) → PUBLISHED (offered in the marketplace) → WITHDRAWN (no longer offered; those who bought it keep
 * it). A withdrawn pack may be published again.
 */
public record Pack(UUID id, Map<String, String> title, Map<String, String> description, List<UUID> exercises,
                   BigDecimal price, String currency, Status status, Instant updatedAt) {

    public enum Status {DRAFT, PUBLISHED, WITHDRAWN}

    public static final int MAX_EXERCISES = 100;

    public Pack {
        if (id == null) throw new IllegalArgumentException("A pack has an id.");
        title = texts(title, 120);
        description = texts(description, 2000);
        if (title.isEmpty()) throw new IllegalArgumentException("A pack has a title, in at least one language.");
        exercises = exercises == null ? List.of() : exercises.stream().distinct().toList();
        if (exercises.size() > MAX_EXERCISES) throw new IllegalArgumentException("At most 100 exercises per pack.");
        status = status == null ? Status.DRAFT : status;
        if (price != null && (price.signum() <= 0 || price.scale() > 2 || price.compareTo(BigDecimal.valueOf(100_000)) > 0)) {
            throw new IllegalArgumentException("A price is positive, with at most two decimals, and at most 100000.");
        }
        if (currency != null && !currency.matches("[A-Z]{3}")) throw new IllegalArgumentException("A currency is an ISO code, e.g. CHF.");
        if (status == Status.PUBLISHED) {
            if (exercises.isEmpty()) throw new IllegalArgumentException("A pack offered for sale holds exercises.");
            if (price == null || currency == null) throw new IllegalArgumentException("A pack offered for sale has a price.");
        }
    }

    public boolean published() {
        return status == Status.PUBLISHED;
    }

    public String titleIn(String lang) {
        return title.getOrDefault(lang, title.values().iterator().next());
    }

    private static Map<String, String> texts(Map<String, String> texts, int max) {
        if (texts == null) return Map.of();
        var kept = new java.util.TreeMap<String, String>();
        texts.forEach((lang, text) -> {
            if (!Vocabulary.LANGUAGES.contains(lang)) throw new IllegalArgumentException("Not a language of the platform: " + lang);
            if (text == null || text.isBlank()) return;
            if (text.length() > max) throw new IllegalArgumentException("At most %d characters.".formatted(max));
            kept.put(lang, text.strip());
        });
        return Map.copyOf(kept);
    }
}
