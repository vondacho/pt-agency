package ch.obya.pta.invoicing.infrastructure.data;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import org.bson.codecs.pojo.annotations.BsonId;

import io.quarkus.mongodb.panache.common.MongoEntity;
import io.quarkus.mongodb.panache.reactive.ReactivePanacheMongoEntityBase;

import ch.obya.pta.invoicing.domain.Order;

/**
 * An order: one document, whose id is the order's (a UUID, as a string). {@code version} detects concurrent changes
 * (a webhook and a reconciliation settling the same order at once).
 */
@MongoEntity(collection = "order")
public class MongoOrderEntity extends ReactivePanacheMongoEntityBase {

    @BsonId
    public String id;
    /** The business the order was placed with. */
    public String tenantId;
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
    public long version;

    /** An order read from the database: it remembers the version it was read at. */
    static final class Loaded extends Order {
        long version;

        Loaded(MongoOrderEntity e) {
            super(UUID.fromString(e.id), UUID.fromString(e.customerId), UUID.fromString(e.articleId), e.articleName,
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
            this.version = e.version;
        }
    }

    MongoOrderEntity set(Order order) {
        id = order.id().toString();
        customerId = order.customer().toString();
        articleId = order.article().toString();
        articleName = order.articleName();
        amount = order.amount();
        currency = order.currency();
        startDate = order.startDate();
        status = order.status();
        checkoutSession = order.checkoutSession();
        checkoutUrl = order.checkoutUrl();
        createdAt = order.createdAt();
        paidAt = order.paidAt();
        activatedAt = order.activatedAt();
        attempts = order.attempts();
        lastError = order.lastError();
        appointment = order.appointment() == null ? null : order.appointment().toString();
        format = order.format();
        refundedAt = order.refundedAt();
        merchantAccount = order.merchantAccount();
        applicationFee = order.applicationFee();
        buyer = order.buyer();
        program = order.program() == null ? null : order.program().toString();
        product = order.isProduct();
        pack = order.pack() == null ? null : order.pack().toString();
        digital = order.isDigital();
        handedOverAt = order.handedOverAt();
        gift = order.gift() == null ? null : order.gift().toString();
        attemptedAt = order.attemptedAt();
        refunding = order.refunding();
        setAside = order.setAside();
        return this;
    }

    Order toDomain() {
        return new Loaded(this);
    }
}
