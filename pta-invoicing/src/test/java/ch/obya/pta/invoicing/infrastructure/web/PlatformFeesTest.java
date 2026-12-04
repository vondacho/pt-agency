package ch.obya.pta.invoicing.infrastructure.web;

import java.time.LocalDate;
import java.util.UUID;

import jakarta.inject.Inject;

import org.junit.jupiter.api.Test;

import io.quarkus.test.junit.QuarkusTest;
import io.smallrye.mutiny.Uni;

import ch.obya.pta.common.tenant.TenantId;
import ch.obya.pta.common.tenant.Tenants;
import ch.obya.pta.invoicing.application.OrderRepository;
import ch.obya.pta.invoicing.domain.Order;

import static io.restassured.RestAssured.given;

/** The platform's fees across businesses, for its operator: no business named in the call. */
@QuarkusTest
class PlatformFeesTest {

    static final String A = "fees-studio-a";
    static final String B = "fees-studio-b";

    @Inject
    OrderRepository orders;

    @Inject
    Tenants tenants;

    private Uni<Order> paid(String tenant, long amount, String currency, String account, long fee, boolean refunded) {
        var order = Order.open(UUID.randomUUID(), UUID.randomUUID(), "Card", amount, currency, LocalDate.now()).payTo(account, fee);
        order.checkout("cs_" + UUID.randomUUID(), "https://checkout.test");
        order.paid();
        if (refunded) order.refunded();
        return tenants.run(TenantId.of(tenant), () -> orders.save(order));
    }

    @Test
    void the_fees_of_every_business_this_month() {
        await(paid(A, 15000, "chf", "acct_a", 750, false));
        await(paid(A, 10000, "chf", "acct_a", 500, true));
        await(paid(A, 2000, "eur", "acct_a", 100, false));
        await(paid(B, 8000, "eur", null, 0, false));
        // an order not paid counts for nothing
        await(tenants.run(TenantId.of(B), () -> orders.save(
                Order.open(UUID.randomUUID(), UUID.randomUUID(), "Card", 5000, "eur", LocalDate.now()))));
        {
            var body = given().when().get("/platform/fees").then().statusCode(200).extract().jsonPath();
            var mine = "businesses.findAll { it.business.startsWith('fees-studio') }";
            org.assertj.core.api.Assertions.assertThat(body.<String>getList(mine + ".business"))
                    .containsExactly(A, A, B);
            org.assertj.core.api.Assertions.assertThat(body.<String>getList(mine + ".currency"))
                    .containsExactly("chf", "eur", "eur");
            org.assertj.core.api.Assertions.assertThat(body.<Integer>getList(mine + ".payments")).containsExactly(2, 1, 1);
            org.assertj.core.api.Assertions.assertThat(body.<Integer>getList(mine + ".amount")).containsExactly(25000, 2000, 8000);
            org.assertj.core.api.Assertions.assertThat(body.<Integer>getList(mine + ".fees")).containsExactly(1250, 100, 0);
            org.assertj.core.api.Assertions.assertThat(body.<Integer>getList(mine + ".refunded")).containsExactly(10000, 0, 0);
            org.assertj.core.api.Assertions.assertThat(body.<Integer>getList(mine + ".feesBack")).containsExactly(500, 0, 0);
        }
    }

    private static void await(Uni<?> work) {
        work.await().atMost(java.time.Duration.ofSeconds(10));
    }

    @Test
    void a_period_ending_before_it_starts_is_refused() {
        given().queryParam("from", "2026-12-10").queryParam("to", "2026-12-01").when().get("/platform/fees")
                .then().statusCode(400);
    }
}
