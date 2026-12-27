package ch.obya.pta.customer.infrastructure.data;

import io.quarkus.arc.profile.IfBuildProfile;
import java.util.List;
import java.util.Map;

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
                .flatMap(e -> upsert(e.set(id, state)))
                .replaceWith(id);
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
