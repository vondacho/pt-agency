package ch.obya.pta.customer.infrastructure.data;

import java.util.List;
import java.util.Map;

import jakarta.enterprise.context.ApplicationScoped;

import com.mongodb.client.model.Filters;

import io.smallrye.mutiny.Uni;

import ch.obya.pta.common.domain.entity.Entity;
import ch.obya.pta.common.domain.util.CommonProblem;
import ch.obya.pta.common.util.search.AttributeFilter;
import ch.obya.pta.customer.domain.aggregate.Customer;
import ch.obya.pta.customer.domain.repository.CustomerRepository;
import ch.obya.pta.customer.domain.vo.CustomerId;

/** Customers in MongoDB: a customer with its subscriptions and requests is one document, so each save is atomic. */
@ApplicationScoped
public class MongoCustomerRepositoryAdapter implements CustomerRepository {

    @Override
    public Uni<Customer> findOne(CustomerId id) {
        return MongoCustomerEntity.<MongoCustomerEntity>findById(id.id().toString())
                .onItem().ifNotNull().transform(MongoCustomerEntity::toDomain);
    }

    @Override
    public Uni<List<Customer>> findByCriteria(Map<String, List<AttributeFilter>> criteria) {
        return MongoCustomerEntity.<MongoCustomerEntity>find(MongoCustomerEntity.byCriteria(criteria)).list()
                .map(l -> l.stream().map(MongoCustomerEntity::toDomain).toList());
    }

    @Override
    public Uni<List<Customer>> findAll() {
        return MongoCustomerEntity.<MongoCustomerEntity>listAll()
                .map(l -> l.stream().map(MongoCustomerEntity::toDomain).toList());
    }

    @Override
    public Uni<List<Customer>> findWithRequestsIn(ch.obya.pta.customer.domain.entity.SubscriptionRequest.Status status) {
        return MongoCustomerEntity.<MongoCustomerEntity>find(Filters.eq("requests.status", status.name())).list()
                .map(l -> l.stream().map(MongoCustomerEntity::toDomain).toList());
    }

    /**
     * Creates or updates a customer together with its subscriptions, which are not part of {@link Customer.State}.
     */
    @Override
    public Uni<CustomerId> save(Entity<Customer, CustomerId, Customer.State> entity) {
        var customer = (Customer) entity;
        return new MongoCustomerEntity().set(customer).persistOrUpdate().replaceWith(customer.id());
    }

    /**
     * Updates the state of an existing customer; its subscriptions are left unchanged.
     */
    @Override
    public Uni<CustomerId> save(CustomerId id, Customer.State state) {
        return MongoCustomerEntity.<MongoCustomerEntity>findById(id.id().toString())
                .onItem().ifNull().failWith(CommonProblem.EntityNotFound.toException("Customer", id.id()))
                .flatMap(e -> e.set(id, state).persistOrUpdate())
                .replaceWith(id);
    }

    @Override
    public Uni<Void> remove(CustomerId id) {
        return MongoCustomerEntity.delete(Filters.eq("_id", id.id().toString())).replaceWithVoid();
    }
}
