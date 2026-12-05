package ch.obya.pta.training.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;

class PackTest {

    private static Pack of(List<UUID> exercises, BigDecimal price, String currency, Pack.Status status) {
        return new Pack(UUID.randomUUID(), Map.of("en", "Strength"), null, exercises, price, currency, status, Instant.now());
    }

    @Test
    void a_draft_may_be_incomplete_a_published_one_not() {
        assertThat(of(List.of(), null, null, null).status()).isEqualTo(Pack.Status.DRAFT);
        assertThatThrownBy(() -> of(List.of(), new BigDecimal("10"), "CHF", Pack.Status.PUBLISHED)).hasMessageContaining("holds exercises");
        assertThatThrownBy(() -> of(List.of(UUID.randomUUID()), null, null, Pack.Status.PUBLISHED)).hasMessageContaining("price");
        assertThat(of(List.of(UUID.randomUUID()), new BigDecimal("19.90"), "CHF", Pack.Status.PUBLISHED).published()).isTrue();
    }

    @Test
    void a_price_is_positive_with_cents_at_most_in_a_currency() {
        assertThatThrownBy(() -> of(List.of(), new BigDecimal("0"), "CHF", null)).hasMessageContaining("positive");
        assertThatThrownBy(() -> of(List.of(), new BigDecimal("1.999"), "CHF", null)).hasMessageContaining("two decimals");
        assertThatThrownBy(() -> of(List.of(), new BigDecimal("10"), "chf", null)).hasMessageContaining("ISO");
    }

    @Test
    void has_a_title_in_a_language_of_the_platform() {
        assertThatThrownBy(() -> new Pack(UUID.randomUUID(), Map.of("en", " "), null, null, null, null, null, Instant.now())).hasMessageContaining("title");
        assertThatThrownBy(() -> new Pack(UUID.randomUUID(), Map.of("it", "Forza"), null, null, null, null, null, Instant.now())).hasMessageContaining("language");
    }
}
