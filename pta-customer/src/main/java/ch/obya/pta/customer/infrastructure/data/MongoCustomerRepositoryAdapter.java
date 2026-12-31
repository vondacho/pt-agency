package ch.obya.pta.customer.infrastructure.data;

import io.quarkus.arc.profile.IfBuildProfile;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import com.mongodb.client.model.Filters;
import com.mongodb.client.model.ReplaceOptions;

import io.smallrye.mutiny.Uni;

import ch.obya.pta.common.domain.entity.Entity;
import ch.obya.pta.common.domain.util.CommonProblem;
import ch.obya.pta.common.util.search.AttributeFilter;
import ch.obya.pta.customer.domain.aggregate.Customer;
import ch.obya.pta.customer.domain.repository.CustomerRepository;
import ch.obya.pta.customer.domain.vo.CustomerId;

/**
 * Customers in MongoDB: a customer with its subscriptions and requests is one document, so each save is atomic. Every
 * query is scoped to the current tenant: another tenant's customer is never found, changed nor removed, even by its id.
 * Kept for later: active with the build profile {@code mongodb} only (PostgreSQL otherwise).
 */
@ApplicationScoped
@IfBuildProfile("mongodb")
public class MongoCustomerRepositoryAdapter implements CustomerRepository {

    /** How often a change is made again on a customer changed meanwhile. */
    private static final int ATTEMPTS = 5;

    @Inject
    MongoTenantScope tenant;

    @Override
    public Uni<Customer> findOne(CustomerId id) {
        return MongoCustomerEntity.<MongoCustomerEntity>find(tenant.byId(id.id().toString())).firstResult()
                .onItem().ifNotNull().transform(MongoCustomerEntity::toDomain);
    }

    @Override
    public Uni<List<Customer>> findByCriteria(Map<String, List<AttributeFilter>> criteria) {
        return MongoCustomerEntity.<MongoCustomerEntity>find(tenant.filter(MongoCustomerEntity.byCriteria(criteria))).list()
                .map(l -> l.stream().map(MongoCustomerEntity::toDomain).toList());
    }

    @Override
    public Uni<List<Customer>> findAll() {
        return MongoCustomerEntity.<MongoCustomerEntity>find(tenant.filter(Filters.empty())).list()
                .map(l -> l.stream().map(MongoCustomerEntity::toDomain).toList());
    }

    @Override
    public Uni<List<Customer>> findWithRequestsIn(ch.obya.pta.customer.domain.entity.SubscriptionRequest.Status status) {
        return MongoCustomerEntity.<MongoCustomerEntity>find(tenant.filter(Filters.eq("requests.status", status.name()))).list()
                .map(l -> l.stream().map(MongoCustomerEntity::toDomain).toList());
    }

    @Override
    public Uni<List<Closing>> closuresToSettle() {
        return MongoCustomerEntity.<MongoCustomerEntity>find(Filters.eq("closure.settled", false)).list()
                .map(l -> l.stream().map(e -> new Closing(e.tenantId, new CustomerId(java.util.UUID.fromString(e.id)))).toList());
    }

    @Override
    public Uni<List<Closing>> closuresToForget(java.time.Instant before) {
        return MongoCustomerEntity.<MongoCustomerEntity>find(Filters.and(Filters.or(Filters.lt("closure.at", before), Filters.ne("closure.erasedAt", null)),
                        Filters.eq("closure.reopenedAt", null), Filters.ne("closure.forgotten", true))).list()
                .map(l -> l.stream().map(e -> new Closing(e.tenantId, new CustomerId(java.util.UUID.fromString(e.id)))).toList());
    }

    @Override
    public Uni<Boolean> knows(String address) {
        var same = Filters.regex("email", "^" + java.util.regex.Pattern.quote(address) + "$", "i");
        return MongoCustomerEntity.count(tenant.filter(same)).map(n -> n > 0);
    }

    /**
     * Creates or updates a customer together with its subscriptions, which are not part of {@link Customer.State}.
     */
    @Override
    public Uni<CustomerId> save(Entity<Customer, CustomerId, Customer.State> entity) {
        var customer = (Customer) entity;
        return upsert(new MongoCustomerEntity().set(customer)).replaceWith(customer.id());
    }

    /**
     * Updates the state of an existing customer; its subscriptions are left unchanged.
     */
    @Override
    public Uni<CustomerId> save(CustomerId id, Customer.State state) {
        return MongoCustomerEntity.<MongoCustomerEntity>find(tenant.byId(id.id().toString())).firstResult()
                .onItem().ifNull().failWith(CommonProblem.EntityNotFound.toException("Customer", id.id()))
                .flatMap(e -> {
                    e.version++;
                    return upsert(e.set(id, state));
                })
                .replaceWith(id);
    }

    @Override
    public <T> Uni<T> change(CustomerId id, Function<Customer, T> change) {
        return change(id, change, ATTEMPTS);
    }

    private <T> Uni<T> change(CustomerId id, Function<Customer, T> change, int attempts) {
        return MongoCustomerEntity.<MongoCustomerEntity>find(tenant.byId(id.id().toString())).firstResult()
                .onItem().ifNull().failWith(CommonProblem.EntityNotFound.toException("Customer", id.id()))
                .flatMap(found -> {
                    var customer = found.toDomain();
                    var result = change.apply(customer);
                    var changed = new MongoCustomerEntity().set(customer);
                    changed.tenantId = tenant.id();
                    changed.version = found.version + 1;
                    // one stored before there were versions has none
                    var unchanged = found.version == 0 ? Filters.in("version", 0L, null) : Filters.eq("version", found.version);
                    return MongoCustomerEntity.<MongoCustomerEntity>mongoCollection()
                            .replaceOne(Filters.and(tenant.byId(changed.id), unchanged), changed)
                            .flatMap(r -> r.getMatchedCount() == 1 ? Uni.createFrom().item(result)
                                    : attempts > 1 ? change(id, change, attempts - 1)
                                    : Uni.createFrom().failure(new IllegalStateException("Customer %s keeps changing".formatted(id.id()))));
                });
    }

    @Override
    public Uni<Void> remove(CustomerId id) {
        return MongoCustomerEntity.delete(tenant.byId(id.id().toString())).replaceWithVoid();
    }

    /** A save filtered on the tenant too: an id taken by another tenant fails on the key, it is never replaced. */
    private Uni<Void> upsert(MongoCustomerEntity document) {
        document.tenantId = tenant.id();
        return MongoCustomerEntity.<MongoCustomerEntity>mongoCollection()
                .replaceOne(tenant.byId(document.id), document, new ReplaceOptions().upsert(true))
                .replaceWithVoid();
    }
}
