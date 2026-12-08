package ch.obya.pta.invoicing.infrastructure.data;

import java.time.LocalDate;
import java.util.UUID;
import java.util.function.Supplier;

import jakarta.inject.Inject;

import org.junit.jupiter.api.Test;

import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.vertx.RunOnVertxContext;
import io.quarkus.test.vertx.UniAsserter;
import io.smallrye.mutiny.Uni;

import ch.obya.pta.common.domain.util.Problem;
import ch.obya.pta.common.tenant.TenantId;
import ch.obya.pta.common.tenant.Tenants;
import ch.obya.pta.invoicing.application.OrderRepository;
import ch.obya.pta.invoicing.domain.Order;

import static org.assertj.core.api.Assertions.assertThat;

/** The storage built (PostgreSQL; MongoDB with the Maven profile mongodb): the same behaviour. */
@QuarkusTest
class OrderRepositoryTest {

    @Inject
    OrderRepository orders;

    @Inject
    Tenants tenants;

    private <T> Uni<T> as(String business, Supplier<Uni<T>> work) {
        return tenants.run(TenantId.of(business), work);
    }

    @RunOnVertxContext
    @Test
    void a_change_made_on_an_order_read_before_another_change_is_refused(UniAsserter asserter) {
        var order = Order.open(UUID.randomUUID(), UUID.randomUUID(), "Monthly group pass", 13900, "chf", LocalDate.now());
        var first = new Order[1];
        var second = new Order[1];
        asserter.execute(() -> as("francois-marques", () -> orders.save(order)));
        asserter.execute(() -> as("francois-marques", () -> orders.findOne(order.id())).invoke(o -> first[0] = o));
        asserter.execute(() -> as("francois-marques", () -> orders.findOne(order.id())).invoke(o -> second[0] = o));
        asserter.execute(() -> {
            first[0].checkout("cs_test_" + order.id(), "https://checkout.example/1");
            return as("francois-marques", () -> orders.save(first[0]));
        });
        asserter.assertFailedWith(() -> {
            second[0].expired();
            return as("francois-marques", () -> orders.save(second[0]));
        }, f -> assertThat(((Problem.Exception) f).code()).isEqualTo("ConcurrentModification"));
        // the first change stays, and the order read again can be changed
        asserter.assertThat(() -> as("francois-marques", () -> orders.findBySession("cs_test_" + order.id())),
                found -> assertThat(found.id()).isEqualTo(order.id()));
        asserter.execute(() -> as("francois-marques", () -> orders.findOne(order.id())
                .flatMap(o -> {
                    o.expired();
                    return orders.save(o);
                })));
        asserter.assertThat(() -> as("francois-marques", () -> orders.findOne(order.id())),
                found -> assertThat(found.status()).isEqualTo(Order.Status.EXPIRED));
        asserter.assertThat(() -> orders.tenantOfSession("cs_test_" + order.id()), t -> assertThat(t).isEqualTo("francois-marques"));
        asserter.assertThat(() -> as("luisa-castaneda", () -> orders.findOne(order.id())), o -> assertThat(o).isNull());
    }
}
