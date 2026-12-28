package ch.obya.pta.invoicing.infrastructure.data.postgresql;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import ch.obya.pta.invoicing.domain.Order;

/**
 * An order as stored: the JSON document of its row (table {@code invoicing.orders}); the row's version detects
 * concurrent changes (a webhook and a reconciliation settling the same order at once).
 */
public class OrderDocument {

    public String customerId;
    public String articleId;
    public String articleName;
    public long amount;
    public String currency;
    public LocalDate startDate;
    public Order.Status status;
    public String checkoutSession;
    public String checkoutUrl;
    public Instant createdAt;
    public Instant paidAt;
    public Instant activatedAt;
    public int attempts;
    public String lastError;
    public String appointment;
    public String format;
    public Instant refundedAt;
    public String merchantAccount;
    public long applicationFee;
    /** For a pack bought by another business: that business. */
    public String buyer;
    public String program;
    /** For a pack of exercises bought by a customer: the pack. */
    public String pack;
    /** For a digital product: opened in the customer's account. */
    public boolean digital;
    /** For a physical product: collected at the studio, when it was handed over. */
    public boolean product;
    public Instant handedOverAt;
    /** The gift it pays for. */
    public String gift;
    public Instant attemptedAt;
    /** What was paid will not be given: the payment is to be given back. */
    public boolean refunding;
    /** Given up before 0.19.0: neither tried nor refunded, left to the agency. */
    public boolean setAside;

    /** An order read from the database: it remembers the version it was read at. */
    static final class Loaded extends Order {
        long version;

        Loaded(String id, long version, OrderDocument e) {
            super(UUID.fromString(id), UUID.fromString(e.customerId), UUID.fromString(e.articleId), e.articleName,
                    e.amount, e.currency, e.startDate, e.createdAt, e.status, e.checkoutSession, e.checkoutUrl,
                    e.paidAt, e.activatedAt, e.attempts, e.lastError);
            appointment(e.appointment == null ? null : UUID.fromString(e.appointment), e.format, e.refundedAt);
            payTo(e.merchantAccount, e.applicationFee);
            licence(e.buyer);
            program(e.program == null ? null : UUID.fromString(e.program));
            product(e.product, e.handedOverAt);
            pack(e.pack == null ? null : UUID.fromString(e.pack));
            digital(e.digital);
            gift(e.gift == null ? null : UUID.fromString(e.gift), e.attemptedAt);
            waiting(e.refunding, e.setAside);
            this.version = version;
        }
    }

    static OrderDocument of(Order order) {
        var d = new OrderDocument();
        d.customerId = order.customer().toString();
        d.articleId = order.article().toString();
        d.articleName = order.articleName();
        d.amount = order.amount();
        d.currency = order.currency();
        d.startDate = order.startDate();
        d.status = order.status();
        d.checkoutSession = order.checkoutSession();
        d.checkoutUrl = order.checkoutUrl();
        d.createdAt = order.createdAt();
        d.paidAt = order.paidAt();
        d.activatedAt = order.activatedAt();
        d.attempts = order.attempts();
        d.lastError = order.lastError();
        d.appointment = order.appointment() == null ? null : order.appointment().toString();
        d.format = order.format();
        d.refundedAt = order.refundedAt();
        d.merchantAccount = order.merchantAccount();
        d.applicationFee = order.applicationFee();
        d.buyer = order.buyer();
        d.program = order.program() == null ? null : order.program().toString();
        d.product = order.isProduct();
        d.pack = order.pack() == null ? null : order.pack().toString();
        d.digital = order.isDigital();
        d.handedOverAt = order.handedOverAt();
        d.gift = order.gift() == null ? null : order.gift().toString();
        d.attemptedAt = order.attemptedAt();
        d.refunding = order.refunding();
        d.setAside = order.setAside();
        return d;
    }
}
