package ch.obya.pta.customer.domain.repository;

import io.smallrye.mutiny.Uni;

import ch.obya.pta.common.domain.repository.EntityRepository;
import ch.obya.pta.customer.domain.aggregate.Customer;
import ch.obya.pta.customer.domain.vo.CustomerId;

public interface CustomerRepository extends EntityRepository<Customer, CustomerId, Customer.State> {

    /** The customers with at least one subscription request in that status. */
    Uni<java.util.List<Customer>> findWithRequestsIn(ch.obya.pta.customer.domain.entity.SubscriptionRequest.Status status);

    /**
     * Changes the customer as they are now: when they were changed meanwhile, the change is made again on what they have
     * become, so that none is lost ({@code change} may be called several times). Fails when there is no such customer.
     *
     * @return what {@code change} returned
     */
    <T> Uni<T> change(CustomerId id, java.util.function.Function<Customer, T> change);

    /** Whether a customer has the e-mail address, in capitals or not. */
    Uni<Boolean> knows(String address);
}

