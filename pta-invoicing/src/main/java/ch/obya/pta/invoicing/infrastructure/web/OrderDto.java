package ch.obya.pta.invoicing.infrastructure.web;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import ch.obya.pta.invoicing.domain.Order;

/**
 * @param amount      in the currency's minor unit (centimes)
 * @param checkoutUrl where the customer pays, while the order is pending
 * @param lastError   why the activation of a paid order failed, if it did
 * @param buyer       for what another business bought: that business
 * @param product     a physical product, collected at the studio; {@code handedOverAt} once it was
 * @param pack        the pack of exercises a customer bought, opened in their account once activated
 * @param digital     a digital product, opened in the customer's account once activated
 * @param refunding   what was paid cannot be given, or was paid twice: the payment is about to be given back
 * @param gift        the gift it pays for: its link leaves once activated; {@code customer} is then who pays
 */
public record OrderDto(UUID id, UUID customer, UUID article, String articleName, long amount, String currency,
                       LocalDate startDate, String status, String checkoutUrl, Instant createdAt, Instant paidAt,
                       Instant activatedAt, String lastError, UUID appointment, String format, Instant refundedAt,
                       String buyer, UUID program, boolean product, Instant handedOverAt, UUID pack, boolean digital,
                       UUID gift, boolean refunding) {

    static OrderDto from(Order order) {
        return new OrderDto(order.id(), order.customer(), order.article(), order.articleName(), order.amount(),
                order.currency(), order.startDate(), order.status().name(),
                order.status() == Order.Status.PENDING ? order.checkoutUrl() : null,
                order.createdAt(), order.paidAt(), order.activatedAt(), order.lastError(),
                order.appointment(), order.format(), order.refundedAt(), order.buyer(), order.program(),
                order.isProduct(), order.handedOverAt(), order.pack(), order.isDigital(), order.gift(), order.awaitsRefund());
    }
}
