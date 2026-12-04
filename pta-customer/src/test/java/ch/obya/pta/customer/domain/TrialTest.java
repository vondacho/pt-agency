package ch.obya.pta.customer.domain;

import java.time.LocalDate;

import org.junit.jupiter.api.Test;

import ch.obya.pta.common.domain.vo.Validity;
import ch.obya.pta.customer.domain.entity.Subscription;
import ch.obya.pta.customer.domain.util.Samples;
import ch.obya.pta.customer.domain.vo.ArticleId;

import static org.assertj.core.api.Assertions.assertThat;

/** Who may take a business's trial: who has never been its customer. */
class TrialTest {

    static final ArticleId TRIAL = ArticleId.create();

    @Test
    void someone_new_is_a_newcomer_even_with_the_trial_asked_at_the_desk() {
        var customer = Samples.oneCustomer.get();
        assertThat(customer.newcomer(TRIAL)).isTrue();
        customer.request(TRIAL);
        assertThat(customer.newcomer(TRIAL)).isTrue();
    }

    @Test
    void a_request_for_another_article_or_any_subscription_ever_ends_it() {
        var asking = Samples.oneCustomer.get();
        asking.request(ArticleId.create());
        assertThat(asking.newcomer(TRIAL)).isFalse();

        var holding = Samples.oneCustomer.get();
        holding.add(new Subscription(new Validity(LocalDate.now().minusYears(2), LocalDate.now().minusYears(1)), null, 0, ArticleId.create()));
        assertThat(holding.newcomer(TRIAL)).isFalse();

        var tried = Samples.oneCustomer.get();
        tried.add(new Subscription(new Validity(LocalDate.now(), LocalDate.now().plusMonths(1)), null, 1, TRIAL));
        assertThat(tried.newcomer(TRIAL)).isFalse();
    }
}
