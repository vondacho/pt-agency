package ch.obya.pta.invoicing.infrastructure.web;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import ch.obya.pta.invoicing.domain.Order;

/**
 * @param amount      in the currency's minor unit (centimes)
 * @param checkoutUrl where the customer pays, while the order is pending
 * @param lastError   why the activation of a paid order failed, if it did
 * @param buyer       for a pack of exercises another business bought: that business
 */
public record OrderDto(UUID id, UUID customer, UUID article, String articleName, long amount, String currency,
                       LocalDate startDate, String status, String checkoutUrl, Instant createdAt, Instant paidAt,
                       Instant activatedAt, String lastError, UUID appointment, String format, Instant refundedAt,
                       String buyer, UUID program) {

    static OrderDto from(Order order) {
        return new OrderDto(order.id(), order.customer(), order.article(), order.articleName(), order.amount(),
                order.currency(), order.startDate(), order.status().name(),
                order.status() == Order.Status.PENDING ? order.checkoutUrl() : null,
                order.createdAt(), order.paidAt(), order.activatedAt(), order.lastError(),
                order.appointment(), order.format(), order.refundedAt(), order.buyer(), order.program());
    }
}
