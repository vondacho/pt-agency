package ch.obya.pta.invoicing.infrastructure.data.postgresql;

import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import jakarta.annotation.PostConstruct;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import tools.jackson.databind.ObjectMapper;

import io.quarkus.arc.profile.UnlessBuildProfile;
import io.smallrye.mutiny.Uni;
import io.vertx.mutiny.sqlclient.Pool;

import ch.obya.pta.common.tenant.TenantContext;
import ch.obya.pta.invoicing.application.OrderRepository;
import ch.obya.pta.invoicing.domain.InvoicingProblem;
import ch.obya.pta.invoicing.domain.Order;
import ch.obya.pta.storage.Documents;
import ch.obya.pta.storage.Where;

/**
 * Orders in PostgreSQL: one row per order, a JSONB document (pta-storage). Scoped to the current business, but for
 * the platform's questions across businesses (whose a checkout session is, who has orders to activate, what was paid).
 * A write based on an order read before another write is refused (ConcurrentModification). The MongoDB adapter
 * replaces it with the build profile {@code mongodb}.
 */
@ApplicationScoped
@UnlessBuildProfile("mongodb")
public class PgOrderRepository implements OrderRepository {

    @Inject
    Pool pool;

    @Inject
    ObjectMapper json;

    @Inject
    TenantContext tenant;

    private Documents<OrderDocument> orders;

    @PostConstruct
    void init() {
        orders = new Documents<>(pool, json, "invoicing", "orders", OrderDocument.class);
    }

    @Override
    public Uni<Order> save(Order order) {
        var id = order.id().toString();
        Uni<Long> read = order instanceof OrderDocument.Loaded loaded
                ? Uni.createFrom().item(loaded.version)
                : orders.findVersioned(business(), id).map(v -> v == null ? 0L : v.version());
        return read.flatMap(version -> orders.putIfVersion(business(), id, OrderDocument.of(order), version)
                        .map(written -> {
                            if (!written) throw (RuntimeException) InvoicingProblem.ConcurrentModification.toException(id).get();
                            return version + 1;
                        }))
                .invoke(version -> {
                    if (order instanceof OrderDocument.Loaded loaded) loaded.version = version;
                })
                .replaceWith(order);
    }

    @Override
    public Uni<Order> findOne(UUID id) {
        return orders.findVersioned(business(), id.toString()).onItem().ifNotNull().transform(PgOrderRepository::toDomain);
    }

    @Override
    public Uni<Order> findBySession(String session) {
        return list(Where.of("data->>'checkoutSession' = ?", session), null)
                .map(l -> l.isEmpty() ? null : l.get(0));
    }

    @Override
    public Uni<List<Order>> findByCustomer(UUID customer) {
        return list(Where.of("data->>'customerId' = ?", customer.toString()), "data->>'createdAt' desc");
    }

    @Override
    public Uni<List<Order>> findByStatus(Order.Status status) {
        return list(Where.of("data->>'status' = ?", status.name()), "data->>'createdAt'");
    }

    @Override
    public Uni<Boolean> sold(UUID article) {
        return list(Where.of("data->>'articleId' = ? and data->>'status' in ('PAID', 'ACTIVATED')", article.toString()), null)
                .map(l -> !l.isEmpty());
    }

    @Override
    public Uni<List<Order>> findGifts() {
        return list(Where.of("data->>'gift' is not null and data->>'status' in ('PAID', 'ACTIVATED', 'REFUNDED')"), "data->>'createdAt' desc");
    }

    @Override
    public Uni<List<Order>> findPaid(int most) {
        return list(Where.of("data->>'status' in ('PAID', 'ACTIVATED', 'REFUNDED')"),
                "(data->>'paidAt')::timestamptz desc nulls last limit " + most);
    }

    @Override
    public Uni<List<Order>> findToCollect() {
        return list(Where.of("data->>'status' = ? and data->>'product' = 'true' and data->>'handedOverAt' is null",
                Order.Status.ACTIVATED.name()), "data->>'createdAt'");
    }

    @Override
    public Uni<String> tenantOfSession(String session) {
        return orders.acrossBusinesses(Where.of("data->>'checkoutSession' = ?", session), null)
                .map(l -> l.isEmpty() ? null : l.get(0).tenant());
    }

    @Override
    public Uni<List<String>> tenantsAwaitingActivation() {
        return orders.tenantsWhere(Where.of("data->>'status' = ?", Order.Status.PAID.name()));
    }

    @Override
    public Uni<List<Paid>> paidBy(UUID customer) {
        return orders.acrossBusinesses(Where.of("data->>'customerId' = ? and data->>'status' in ('PAID', 'ACTIVATED')", customer.toString()),
                        "data->>'createdAt' desc")
                .map(l -> l.stream().map(o -> new Paid(o.tenant(), toDomain(o.document()))).toList());
    }

    @Override
    public Uni<List<Paid>> paidBetween(Instant from, Instant to) {
        return orders.acrossBusinesses(Where.of("(data->>'paidAt')::timestamptz >= ? and (data->>'paidAt')::timestamptz < ?",
                                from.atOffset(ZoneOffset.UTC), to.atOffset(ZoneOffset.UTC)),
                        "(data->>'paidAt')::timestamptz")
                .map(l -> l.stream().map(o -> new Paid(o.tenant(), toDomain(o.document()))).toList());
    }

    private Uni<List<Order>> list(Where where, String order) {
        return orders.listVersioned(business(), where, order)
                .map(l -> l.stream().map(PgOrderRepository::toDomain).toList());
    }

    private static Order toDomain(Documents.Versioned<OrderDocument> v) {
        return new OrderDocument.Loaded(v.id(), v.version(), v.data());
    }

    private String business() {
        return tenant.current().value();
    }
}
