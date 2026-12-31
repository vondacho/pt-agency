package ch.obya.pta.customer.domain.vo;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ClosureTest {

    private static final Instant MONDAY = Instant.parse("2030-01-07T10:00:00Z");
    private static final Closure CLOSED = Closure.of(Closure.By.CLIENT, MONDAY);

    @Test
    void what_was_booked_since_it_is_open_again_stays() {
        var later = MONDAY.plus(Duration.ofHours(2));
        assertThat(CLOSED.until(later)).isEqualTo(later);
        assertThat(CLOSED.reopened(MONDAY.plus(Duration.ofHours(1))).until(later)).isEqualTo(MONDAY.plus(Duration.ofHours(1)));
    }

    @Test
    void is_tried_again_a_minute_later_until_it_is_settled() {
        assertThat(CLOSED.toSettle(MONDAY)).isTrue();
        assertThat(CLOSED.trying(MONDAY).toSettle(MONDAY.plusSeconds(10))).isFalse();
        assertThat(CLOSED.trying(MONDAY).toSettle(MONDAY.plusSeconds(60))).isTrue();
        assertThat(CLOSED.bookingKnows(List.of()).trainingKnows().customerKnows().toSettle(MONDAY.plusSeconds(60))).isFalse();
    }

    @Test
    void the_e_mail_is_of_no_use_once_open_again_nor_days_later() {
        assertThat(CLOSED.toMail(MONDAY.plus(Duration.ofHours(30)))).isTrue();
        assertThat(CLOSED.toMail(MONDAY.plus(Duration.ofDays(3)))).isFalse();
        assertThat(CLOSED.reopened(MONDAY.plusSeconds(60)).toMail(MONDAY.plusSeconds(70))).isFalse();
    }
}
