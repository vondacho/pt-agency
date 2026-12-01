package ch.obya.pta.invoicing.infrastructure.data;

import java.util.List;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;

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
 * caller reads again and retries.
 */
@ApplicationScoped
public class MongoOrderRepositoryAdapter implements OrderRepository {

    @Override
    public Uni<Order> save(Order order) {
        var document = new MongoOrderEntity().set(order);
        Uni<Long> read = order instanceof MongoOrderEntity.Loaded loaded
                ? Uni.createFrom().item(loaded.version)
                : MongoOrderEntity.<MongoOrderEntity>findById(document.id).map(e -> e == null ? null : e.version);
        return read.flatMap(version -> version == null ? insert(document) : replace(document, version))
                .invoke(version -> {
                    if (order instanceof MongoOrderEntity.Loaded loaded) loaded.version = version;
                })
                .replaceWith(order);
    }

    @Override
    public Uni<Order> findOne(UUID id) {
        return MongoOrderEntity.<MongoOrderEntity>findById(id.toString())
                .onItem().ifNotNull().transform(MongoOrderEntity::toDomain);
    }

    @Override
    public Uni<Order> findBySession(String session) {
        return MongoOrderEntity.<MongoOrderEntity>find(Filters.eq("checkoutSession", session)).firstResult()
                .onItem().ifNotNull().transform(MongoOrderEntity::toDomain);
    }

    @Override
    public Uni<List<Order>> findByCustomer(UUID customer) {
        return MongoOrderEntity.<MongoOrderEntity>find(Filters.eq("customerId", customer.toString()), Sorts.descending("createdAt"))
                .list().map(MongoOrderRepositoryAdapter::toDomain);
    }

    @Override
    public Uni<List<Order>> findByStatus(Order.Status status) {
        return MongoOrderEntity.<MongoOrderEntity>find(Filters.eq("status", status.name()), Sorts.ascending("createdAt"))
                .list().map(MongoOrderRepositoryAdapter::toDomain);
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
                .replaceOne(Filters.and(Filters.eq("_id", document.id), Filters.eq("version", version)), document)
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
