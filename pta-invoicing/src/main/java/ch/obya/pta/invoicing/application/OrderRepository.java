package ch.obya.pta.invoicing.application;

import java.util.List;
import java.util.UUID;

import io.smallrye.mutiny.Uni;

import ch.obya.pta.invoicing.domain.Order;

public interface OrderRepository {

    Uni<Order> save(Order order);

    /** The order, or a null item. */
    Uni<Order> findOne(UUID id);

    /** The order of a checkout session, or a null item. */
    Uni<Order> findBySession(String session);

    /** The customer's orders, latest first. */
    Uni<List<Order>> findByCustomer(UUID customer);

    Uni<List<Order>> findByStatus(Order.Status status);

    /** Whether customers paid for the article, and were not refunded. */
    Uni<Boolean> sold(UUID article);

    /** The orders of gifts that were paid, refunded since or not, latest first. */
    Uni<List<Order>> findGifts();

    /** What was paid to the business, refunded since or not, the latest payment first; the {@code most} latest. */
    Uni<List<Order>> findPaid(int most);

    /** The products paid and not handed over yet, oldest first. */
    Uni<List<Order>> findToCollect();

    /**
     * The business of a checkout session's order, or a null item: the payment provider's notifications name no
     * business, but each session belongs to one order. Not scoped to the current tenant.
     */
    Uni<String> tenantOfSession(String session);

    /** The businesses having paid orders still to activate. Not scoped to the current tenant. */
    Uni<List<String>> tenantsAwaitingActivation();

    /** A paid order of some business, for the platform's reports. */
    record Paid(String tenant, Order order) {
    }

    /** The orders the customer (or the business standing as one) paid, not refunded, across businesses, latest first. */
    Uni<List<Paid>> paidBy(UUID customer);

    /** The orders paid in {@code [from, to)}, across businesses (refunded since included). */
    Uni<List<Paid>> paidBetween(java.time.Instant from, java.time.Instant to);
}
