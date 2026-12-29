package ch.obya.pta.invoicing.infrastructure.data;

import io.quarkus.arc.profile.IfBuildProfile;
import java.util.List;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import com.mongodb.ErrorCategory;
import com.mongodb.MongoWriteException;
import com.mongodb.client.model.Filters;
import com.mongodb.client.model.Sorts;

import io.smallrye.mutiny.Uni;

import ch.obya.pta.invoicing.application.OrderRepository;
import ch.obya.pta.invoicing.domain.InvoicingProblem;
import ch.obya.pta.invoicing.domain.Order;

/**
 * Orders in MongoDB, one document each. A save replaces an order only if its version is still the one read
 * (optimistic locking): a change made meanwhile fails with {@link InvoicingProblem#ConcurrentModification}, and the
 * caller reads again and retries. Every query is scoped to the current tenant, but the two that find which tenant a
 * notification or a retry acts for.
 * Kept for later: active with the build profile {@code mongodb} only (PostgreSQL otherwise).
 */
@ApplicationScoped
@IfBuildProfile("mongodb")
public class MongoOrderRepositoryAdapter implements OrderRepository {

    @Inject
    MongoTenantScope tenant;

    @Override
    public Uni<Order> save(Order order) {
        var document = new MongoOrderEntity().set(order);
        document.tenantId = tenant.id();
        Uni<Long> read = order instanceof MongoOrderEntity.Loaded loaded
                ? Uni.createFrom().item(loaded.version)
                : MongoOrderEntity.<MongoOrderEntity>find(tenant.byId(document.id)).firstResult().map(e -> e == null ? null : e.version);
        return read.flatMap(version -> version == null ? insert(document) : replace(document, version))
                .invoke(version -> {
                    if (order instanceof MongoOrderEntity.Loaded loaded) loaded.version = version;
                })
                .replaceWith(order);
    }

    @Override
    public Uni<Order> findOne(UUID id) {
        return MongoOrderEntity.<MongoOrderEntity>find(tenant.byId(id.toString())).firstResult()
                .onItem().ifNotNull().transform(MongoOrderEntity::toDomain);
    }

    @Override
    public Uni<Order> findBySession(String session) {
        return MongoOrderEntity.<MongoOrderEntity>find(tenant.filter(Filters.eq("checkoutSession", session))).firstResult()
                .onItem().ifNotNull().transform(MongoOrderEntity::toDomain);
    }

    @Override
    public Uni<List<Order>> findByCustomer(UUID customer) {
        return MongoOrderEntity.<MongoOrderEntity>find(tenant.filter(Filters.eq("customerId", customer.toString())), Sorts.descending("createdAt"))
                .list().map(MongoOrderRepositoryAdapter::toDomain);
    }

    @Override
    public Uni<List<Order>> findByStatus(Order.Status status) {
        return MongoOrderEntity.<MongoOrderEntity>find(tenant.filter(Filters.eq("status", status.name())), Sorts.ascending("createdAt"))
                .list().map(MongoOrderRepositoryAdapter::toDomain);
    }

    @Override
    public Uni<Boolean> sold(UUID article) {
        return MongoOrderEntity.count(tenant.filter(Filters.and(Filters.eq("articleId", article.toString()),
                Filters.in("status", Order.Status.PAID.name(), Order.Status.ACTIVATED.name())))).map(n -> n > 0);
    }

    @Override
    public Uni<List<Order>> findGifts() {
        return MongoOrderEntity.<MongoOrderEntity>find(tenant.filter(Filters.and(Filters.ne("gift", null),
                        Filters.in("status", Order.Status.PAID.name(), Order.Status.ACTIVATED.name(), Order.Status.REFUNDED.name()))), Sorts.descending("createdAt"))
                .list().map(MongoOrderRepositoryAdapter::toDomain);
    }

    @Override
    public Uni<List<Order>> findPaid(int most) {
        return MongoOrderEntity.<MongoOrderEntity>find(tenant.filter(Filters.in("status", Order.Status.PAID.name(),
                        Order.Status.ACTIVATED.name(), Order.Status.REFUNDED.name())), Sorts.descending("paidAt"))
                .page(0, most).list().map(MongoOrderRepositoryAdapter::toDomain);
    }

    @Override
    public Uni<List<Order>> findToCollect() {
        return MongoOrderEntity.<MongoOrderEntity>find(tenant.filter(Filters.and(Filters.eq("status", Order.Status.ACTIVATED.name()),
                        Filters.eq("product", true), Filters.eq("handedOverAt", null))), Sorts.ascending("createdAt"))
                .list().map(MongoOrderRepositoryAdapter::toDomain);
    }

    @Override
    public Uni<String> tenantOfSession(String session) {
        return MongoOrderEntity.<MongoOrderEntity>find(Filters.eq("checkoutSession", session)).firstResult()
                .onItem().ifNotNull().transform(e -> e.tenantId);
    }

    @Override
    public Uni<List<String>> tenantsAwaitingActivation() {
        return MongoOrderEntity.<MongoOrderEntity>mongoCollection()
                .distinct(MongoTenantScope.FIELD, Filters.eq("status", Order.Status.PAID.name()), String.class)
                .collect().asList();
    }

    @Override
    public Uni<List<Paid>> paidBy(UUID customer) {
        return MongoOrderEntity.<MongoOrderEntity>find(Filters.and(Filters.eq("customerId", customer.toString()),
                        Filters.in("status", Order.Status.PAID.name(), Order.Status.ACTIVATED.name())), Sorts.descending("createdAt"))
                .list().map(list -> list.stream().map(e -> new Paid(e.tenantId, e.toDomain())).toList());
    }

    @Override
    public Uni<List<Paid>> paidBetween(java.time.Instant from, java.time.Instant to) {
        return MongoOrderEntity.<MongoOrderEntity>find(Filters.and(Filters.gte("paidAt", from), Filters.lt("paidAt", to)),
                        Sorts.ascending("paidAt"))
                .list().map(list -> list.stream().map(e -> new Paid(e.tenantId, e.toDomain())).toList());
    }

    private static Uni<Long> insert(MongoOrderEntity document) {
        document.version = 0;
        return MongoOrderEntity.<MongoOrderEntity>mongoCollection().insertOne(document)
                .onFailure(MongoOrderRepositoryAdapter::duplicate).transform(f -> conflict(document))
                .replaceWith(document.version);
    }

    private static Uni<Long> replace(MongoOrderEntity document, long version) {
        document.version = version + 1;
        return MongoOrderEntity.<MongoOrderEntity>mongoCollection()
                .replaceOne(Filters.and(Filters.eq(MongoTenantScope.FIELD, document.tenantId), Filters.eq("_id", document.id),
                        Filters.eq("version", version)), document)
                .map(result -> {
                    if (result.getMatchedCount() == 0) throw conflict(document);
                    return document.version;
                });
    }

    private static boolean duplicate(Throwable f) {
        return f instanceof MongoWriteException e && e.getError().getCategory() == ErrorCategory.DUPLICATE_KEY;
    }

    private static RuntimeException conflict(MongoOrderEntity document) {
        return (RuntimeException) InvoicingProblem.ConcurrentModification.toException(document.id).get();
    }

    private static List<Order> toDomain(List<MongoOrderEntity> entities) {
        return entities.stream().map(MongoOrderEntity::toDomain).toList();
    }
}
