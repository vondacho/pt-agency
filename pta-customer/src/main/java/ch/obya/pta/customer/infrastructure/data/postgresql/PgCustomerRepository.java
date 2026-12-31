package ch.obya.pta.customer.infrastructure.data.postgresql;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;

import jakarta.annotation.PostConstruct;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import tools.jackson.databind.ObjectMapper;

import io.quarkus.arc.profile.UnlessBuildProfile;
import io.smallrye.mutiny.Uni;
import io.vertx.mutiny.sqlclient.Pool;

import ch.obya.pta.common.domain.entity.Entity;
import ch.obya.pta.common.domain.util.CommonProblem;
import ch.obya.pta.common.tenant.TenantContext;
import ch.obya.pta.common.util.search.AttributeFilter;
import ch.obya.pta.customer.domain.aggregate.Customer;
import ch.obya.pta.customer.domain.entity.SubscriptionRequest;
import ch.obya.pta.customer.domain.repository.CustomerRepository;
import ch.obya.pta.customer.domain.vo.CustomerId;
import ch.obya.pta.storage.Documents;
import ch.obya.pta.storage.Where;

/**
 * Customers in PostgreSQL: one row per customer with its subscriptions and requests, a JSONB document (pta-storage),
 * so that they are saved together. Every statement names the current business: another business's customer is never
 * found, changed nor removed, even by its id. The MongoDB adapter replaces it with the build profile {@code mongodb}.
 */
@ApplicationScoped
@UnlessBuildProfile("mongodb")
public class PgCustomerRepository implements CustomerRepository {

    @Inject
    Pool pool;

    @Inject
    ObjectMapper json;

    @Inject
    TenantContext tenant;

    private Documents<CustomerDocument> customers;

    @PostConstruct
    void init() {
        customers = new Documents<>(pool, json, "customer", "customer", CustomerDocument.class);
    }

    @Override
    public Uni<Customer> findOne(CustomerId id) {
        return customers.find(business(), id.id().toString()).onItem().ifNotNull().transform(CustomerDocument::toDomain);
    }

    @Override
    public Uni<List<Customer>> findByCriteria(Map<String, List<AttributeFilter>> criteria) {
        var conditions = new ArrayList<Where>();
        criteria.forEach((name, filters) -> filters.forEach(f -> conditions.add(condition(name, f))));
        return list(Where.every(conditions));
    }

    @Override
    public Uni<List<Customer>> findAll() {
        return list(Where.all());
    }

    @Override
    public Uni<List<Customer>> findWithRequestsIn(SubscriptionRequest.Status status) {
        return list(Where.of("data->'requests' @> ?::text::jsonb", "[{\"status\":\"" + status.name() + "\"}]"));
    }

    @Override
    public Uni<Boolean> knows(String address) {
        return customers.count(business(), Where.of("lower(data->>'email') = lower(?)", address)).map(n -> n > 0);
    }

    @Override
    public Uni<List<Closing>> closuresToSettle() {
        return customers.acrossBusinesses(Where.of("data->'closure'->>'settled' = 'false'"), "(data->'closure'->>'at')::timestamptz, id")
                .map(l -> l.stream().map(o -> new Closing(o.tenant(), new CustomerId(java.util.UUID.fromString(o.document().data().id)))).toList());
    }

    @Override
    public Uni<List<Closing>> closuresToForget(java.time.Instant before) {
        var due = Where.of("data->'closure'->>'reopenedAt' is null"
                + " and ((data->'closure'->>'at')::timestamptz < ? or data->'closure'->>'erasedAt' is not null)"
                + " and coalesce(data->'closure'->>'forgotten', 'false') = 'false'", before.atOffset(java.time.ZoneOffset.UTC));
        return customers.acrossBusinesses(due, "(data->'closure'->>'at')::timestamptz, id")
                .map(l -> l.stream().map(o -> new Closing(o.tenant(), new CustomerId(java.util.UUID.fromString(o.document().data().id)))).toList());
    }

    /** Creates or updates a customer together with its subscriptions, which are not part of {@link Customer.State}. */
    @Override
    public Uni<CustomerId> save(Entity<Customer, CustomerId, Customer.State> entity) {
        var customer = (Customer) entity;
        return customers.put(business(), customer.id().id().toString(), new CustomerDocument().set(customer))
                .replaceWith(customer.id());
    }

    /** Updates the state of an existing customer; its subscriptions and requests are left unchanged. */
    @Override
    public Uni<CustomerId> save(CustomerId id, Customer.State state) {
        return customers.update(business(), id.id().toString(), d -> d.set(id, state))
                .onItem().ifNull().failWith(CommonProblem.EntityNotFound.toException("Customer", id.id()))
                .replaceWith(id);
    }

    @Override
    public <T> Uni<T> change(CustomerId id, Function<Customer, T> change) {
        return Uni.createFrom().deferred(() -> {
            var result = new AtomicReference<T>();
            return customers.update(business(), id.id().toString(), d -> {
                        var customer = d.toDomain();
                        result.set(change.apply(customer));
                        return new CustomerDocument().set(customer);
                    })
                    .onItem().ifNull().failWith(CommonProblem.EntityNotFound.toException("Customer", id.id()))
                    .map(x -> result.get());
        });
    }

    @Override
    public Uni<Void> remove(CustomerId id) {
        return customers.delete(business(), id.id().toString()).replaceWithVoid();
    }

    private Uni<List<Customer>> list(Where where) {
        return customers.list(business(), where, "data->>'lastName', data->>'firstName', id")
                .map(l -> l.stream().map(CustomerDocument::toDomain).toList());
    }

    private String business() {
        return tenant.current().value();
    }

    /** An attribute filter as SQL: the attribute's expression is ours, the value is bound. */
    private static Where condition(String attribute, AttributeFilter filter) {
        var expression = switch (attribute) {
            case "id" -> "id";
            case "birth" -> "(data->>'birth')::date";
            case "lastName", "firstName", "gender", "streetNo", "zip", "city", "region", "country", "email", "phone" ->
                    "data->>'" + attribute + "'";
            default -> throw new IllegalArgumentException("Unknown attribute: " + attribute);
        };
        return Where.compare(expression, comparison(filter.operator()), CustomerDocument.toParameter(filter.value()));
    }

    private static String comparison(AttributeFilter.Operator operator) {
        return switch (operator) {
            case EQUALS -> "=";
            case NOT_EQUALS -> "<>";
            case GREATER_THAN -> ">";
            case GREATER_THAN_EQUALS -> ">=";
            case LESS_THAN -> "<";
            case LESS_THAN_EQUALS -> "<=";
            case LIKE -> "like";
        };
    }
}
