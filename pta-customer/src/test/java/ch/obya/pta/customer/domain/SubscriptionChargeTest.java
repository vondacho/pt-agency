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
}
