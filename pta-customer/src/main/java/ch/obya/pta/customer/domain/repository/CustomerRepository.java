package ch.obya.pta.customer.domain.repository;

import io.smallrye.mutiny.Uni;

import ch.obya.pta.common.domain.repository.EntityRepository;
import ch.obya.pta.customer.domain.aggregate.Customer;
import ch.obya.pta.customer.domain.vo.CustomerId;

public interface CustomerRepository extends EntityRepository<Customer, CustomerId, Customer.State> {

    /** The customers with at least one subscription request in that status. */
    Uni<java.util.List<Customer>> findWithRequestsIn(ch.obya.pta.customer.domain.entity.SubscriptionRequest.Status status);

    /** Whether a customer has the e-mail address, in capitals or not. */
    Uni<Boolean> knows(String address);
}

