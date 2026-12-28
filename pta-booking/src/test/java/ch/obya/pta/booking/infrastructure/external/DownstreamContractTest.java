package ch.obya.pta.booking.infrastructure.external;

import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import jakarta.inject.Inject;

import org.junit.jupiter.api.Test;

import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusTest;

import ch.obya.pta.acceptance.MicrocksResource;
import ch.obya.pta.booking.domain.vo.Subscription;
import ch.obya.pta.booking.domain.vo.ArticleId;
import ch.obya.pta.booking.domain.vo.ParticipantId;
import ch.obya.pta.booking.infrastructure.external.customer.CustomerProfileAdapter;
import ch.obya.pta.booking.infrastructure.external.shopping.ArticleStoreAdapter;
import ch.obya.pta.common.domain.util.Problem;
import ch.obya.pta.common.tenant.TenantId;
import ch.obya.pta.common.tenant.Tenants;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The HTTP contracts pta-booking relies on, with pta-customer and pta-shopping played by Microcks from their own examples,
 * which each of them checks against itself.
 */
@QuarkusTest
@QuarkusTestResource(MicrocksResource.class)
class DownstreamContractTest {

    static final Duration TIMEOUT = Duration.ofSeconds(10);

    static final TenantId FABIEN = TenantId.of("fabien-gerard");
    static final TenantId LUCIA = TenantId.of("lucia-nunez");
    static final String ALICE = "20000000-0000-0000-0000-00000000000a";
    /** Offered one session. */
    static final String HUGO = "20000000-0000-0000-0000-00000000000c";
    static final String BOOTCAMP = "10000000-0000-0000-0000-000000000003";
    /** Lucia's: another business has no such session. */
    static final String ZUMBA = "11000000-0000-0000-0000-000000000001";
    /** A pass, not a course. */
    static final String GROUP_CARD = "50000000-0000-0000-0000-000000000004";

    @Inject
    CustomerProfileAdapter customers;

    @Inject
    ArticleStoreAdapter articles;

    @Inject
    Tenants tenants;

    private List<Subscription> subscriptionsOf(String participant, LocalDate day) {
        return tenants.run(FABIEN, () -> customers.validSubscriptionsOf(new ParticipantId(UUID.fromString(participant)), day).collect().asList())
                .await().atMost(TIMEOUT);
    }

    private List<String> openedBy(TenantId business, String article) {
        return tenants.run(business, () -> articles.eligibleSubscriptionsFor(new ArticleId(UUID.fromString(article))).collect().asList())
                .await().atMost(TIMEOUT).stream().map(a -> a.id().toString()).toList();
    }

    private Integer cancellationHoursOf(String article) {
        return tenants.run(FABIEN, () -> articles.cancellationHoursOf(new ArticleId(UUID.fromString(article)))).await().atMost(TIMEOUT);
    }

    @Test
    void subscriptions_are_requested_for_the_session_day_and_mapped() {
        var today = LocalDate.now();

        assertThat(subscriptionsOf(ALICE, today.plusDays(10))).singleElement().satisfies(s -> {
            assertThat(s.offered()).isFalse();
            assertThat(s.id().id()).hasToString("40000000-0000-0000-0000-000000000001");
            assertThat(s.articleId().id()).hasToString("50000000-0000-0000-0000-000000000001");
            assertThat(s.validity().to()).isEqualTo(today.plusDays(335));
        });
        assertThat(subscriptionsOf(HUGO, today.plusDays(10))).singleElement().satisfies(s -> {
            assertThat(s.offered()).isTrue();
            assertThat(s.credits()).isEqualTo(1);
        });
        // the day is told: Alice's pass is over by then
        assertThat(subscriptionsOf(ALICE, LocalDate.of(2100, 1, 1))).isEmpty();
    }

    @Test
    void unknown_participant_holds_no_subscription() {
        assertThat(subscriptionsOf(UUID.randomUUID().toString(), LocalDate.now())).isEmpty();
    }

    @Test
    void failing_customer_service_is_not_reported_as_no_subscription() {
        MicrocksResource.outOfOrder("pta-customer", "Customer API", "GET /customers/{id}/subscriptions");
        try {
            assertThatThrownBy(() -> subscriptionsOf(ALICE, LocalDate.now()))
                    .isInstanceOf(Problem.Exception.class)
                    .hasMessageContaining("503")
                    .satisfies(e -> assertThat(((Problem.Exception) e).code()).isEqualTo("ServiceUnavailable"));
        } finally {
            MicrocksResource.inOrder("pta-customer");
        }
    }

    @Test
    void eligible_subscription_articles_are_requested_and_mapped() {
        assertThat(openedBy(LUCIA, ZUMBA))
                .containsExactly("51000000-0000-0000-0000-000000000001", "51000000-0000-0000-0000-000000000002");
    }

    @Test
    void the_course_cancellation_deadline_is_read_from_the_article() {
        assertThat(cancellationHoursOf(BOOTCAMP)).isEqualTo(12);
        assertThat(cancellationHoursOf(GROUP_CARD)).isNull();
    }

    @Test
    void the_business_is_passed_on_to_the_service_called() {
        assertThat(openedBy(LUCIA, ZUMBA)).isNotEmpty();
        // the same question for another business: refused, so the answer depends on the business told
        assertThatThrownBy(() -> openedBy(FABIEN, ZUMBA)).isInstanceOf(Problem.Exception.class).hasMessageContaining("404");
    }
}
