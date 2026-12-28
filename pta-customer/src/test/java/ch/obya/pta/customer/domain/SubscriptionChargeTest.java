package ch.obya.pta.customer.domain;

import java.time.LocalDate;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import ch.obya.pta.common.domain.util.Problem;
import ch.obya.pta.common.domain.vo.Quota;
import ch.obya.pta.common.domain.vo.Validity;
import ch.obya.pta.customer.domain.entity.Subscription;
import ch.obya.pta.customer.domain.vo.ArticleId;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** A pass pays for the sessions booked with it: once each, and back when cancelled. */
class SubscriptionChargeTest {

    private static Subscription pass(int sessions) {
        return new Subscription(new Validity(LocalDate.now(), LocalDate.now().plusYears(1)), new Quota(0, sessions), sessions,
                new ArticleId(UUID.randomUUID()));
    }

    @Test
    void a_limited_pass_spends_a_credit_per_session_once_and_gets_it_back() {
        var pass = pass(2);
        pass.chargeFor("s1");
        pass.chargeFor("s1"); // the same booking notified again
        assertThat(pass.state().credits()).isEqualTo(1);
        pass.chargeFor("s2");
        assertThat(pass.state().credits()).isZero();
        assertThatThrownBy(() -> pass.chargeFor("s3"))
                .satisfies(e -> assertThat(((Problem.Exception) e).code()).isEqualTo("SubscriptionWithoutCredit"));

        pass.refundFor("s1");
        pass.refundFor("s1");
        pass.refundFor("never-paid");
        assertThat(pass.state().credits()).isEqualTo(1);
        assertThat(pass.charges()).containsExactly("s2");
    }

    @Test
    void an_unlimited_subscription_records_sessions_without_counting() {
        var unlimited = new Subscription(new Validity(LocalDate.now(), LocalDate.now().plusYears(1)), null, 0,
                new ArticleId(UUID.randomUUID()));
        unlimited.chargeFor("s1");
        unlimited.chargeFor("s2");
        assertThat(unlimited.state().credits()).isZero();
        assertThat(unlimited.charges()).containsExactly("s1", "s2");
        unlimited.refundFor("s1");
        assertThat(unlimited.state().credits()).isZero();
    }

    @Test
    void what_was_said_last_of_a_session_counts_whatever_the_order_it_comes_in() {
        var first = java.time.Instant.parse("2026-12-28T10:00:00Z");
        var pass = pass(2);
        // booked, cancelled, booked again: the cancellation comes last
        pass.chargeFor("s1", first);
        pass.chargeFor("s1", first.plusSeconds(2));
        pass.refundFor("s1", first.plusSeconds(1), null);
        assertThat(pass.state().credits()).isEqualTo(1);

        // a booking never charged (not confirmed), then booked and confirmed
        pass.refundFor("s2", first, null);
        pass.chargeFor("s2", first.plusSeconds(1));
        assertThat(pass.state().credits()).isZero();
    }

    @Test
    void a_session_the_business_cancelled_lengthens_a_limited_pass_once() {
        var now = java.time.Instant.now();
        var today = LocalDate.now();
        var ending = new Subscription(new Validity(today.minusDays(20), today), new Quota(0, 2), 1, new ArticleId(UUID.randomUUID()));
        ending.refundFor("s1", now, today.plusDays(14));
        ending.refundFor("s1", now, today.plusDays(15)); // the same event, the day after
        assertThat(ending.state().validity().to()).isEqualTo(today.plusDays(14));

        var unlimited = new Subscription(new Validity(today.minusDays(20), today), null, 0, new ArticleId(UUID.randomUUID()));
        unlimited.refundFor("s1", now, today.plusDays(14));
        assertThat(unlimited.state().validity().to()).isEqualTo(today);
    }
}
