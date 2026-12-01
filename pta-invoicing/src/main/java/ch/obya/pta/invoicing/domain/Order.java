package ch.obya.pta.invoicing.domain;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import lombok.Getter;
import lombok.experimental.Accessors;

import ch.obya.pta.common.domain.util.CommonProblem;

import static ch.obya.pta.common.domain.util.CommonProblem.ifNullThrow;
import static ch.obya.pta.common.domain.util.CommonProblem.ifThrow;

/**
 * A subscription or pass bought online by a customer.
 * <p>
 * PENDING (checkout open) → PAID → ACTIVATED (the subscription exists in pta-customer);
 * PENDING → EXPIRED (checkout abandoned) or FAILED (payment refused).
 * A PAID order whose activation failed keeps the error and is activated again later.
 */
@Getter
@Accessors(fluent = true)
public class Order {

    public enum Status {
        PENDING, PAID, ACTIVATED, EXPIRED, FAILED
    }

    /** Activation attempts after which an order waits for the agency. */
    public static final int MAX_ATTEMPTS = 10;

    private final UUID id;
    private final UUID customer;
    private final UUID article;
    private final String articleName;
    /** In the currency's minor unit, e.g. centimes. */
    private final long amount;
    private final String currency;
    private final LocalDate startDate;
    private final Instant createdAt;
    private Status status;
    private String checkoutSession;
    private String checkoutUrl;
    private Instant paidAt;
    private Instant activatedAt;
    private int attempts;
    private String lastError;

    public Order(UUID id, UUID customer, UUID article, String articleName, long amount, String currency, LocalDate startDate,
                 Instant createdAt, Status status, String checkoutSession, String checkoutUrl, Instant paidAt,
                 Instant activatedAt, int attempts, String lastError) {
        ifNullThrow(id, CommonProblem.AttributeNotNull.toException("Order.id"));
        ifNullThrow(customer, CommonProblem.AttributeNotNull.toException("Order.customer"));
        ifNullThrow(article, CommonProblem.AttributeNotNull.toException("Order.article"));
        ifNullThrow(articleName, CommonProblem.AttributeNotNull.toException("Order.articleName"));
        ifNullThrow(currency, CommonProblem.AttributeNotNull.toException("Order.currency"));
        ifNullThrow(startDate, CommonProblem.AttributeNotNull.toException("Order.startDate"));
        ifNullThrow(status, CommonProblem.AttributeNotNull.toException("Order.status"));
        ifThrow(() -> amount <= 0, InvoicingProblem.AmountInvalid.toException(amount));
        this.id = id;
        this.customer = customer;
        this.article = article;
        this.articleName = articleName;
        this.amount = amount;
        this.currency = currency;
        this.startDate = startDate;
        this.createdAt = createdAt;
        this.status = status;
        this.checkoutSession = checkoutSession;
        this.checkoutUrl = checkoutUrl;
        this.paidAt = paidAt;
        this.activatedAt = activatedAt;
        this.attempts = attempts;
        this.lastError = lastError;
    }

    /** A new order, waiting for its checkout. */
    public static Order open(UUID customer, UUID article, String articleName, long amount, String currency, LocalDate startDate) {
        return new Order(UUID.randomUUID(), customer, article, articleName, amount, currency, startDate,
                Instant.now(), Status.PENDING, null, null, null, null, 0, null);
    }

    /** The provider's checkout where the customer pays. */
    public void checkout(String session, String url) {
        ifThrow(() -> status != Status.PENDING, InvoicingProblem.IllegalTransition.toException(id, status, "checked out"));
        this.checkoutSession = session;
        this.checkoutUrl = url;
    }

    /** Payment received. Idempotent: a payment notified again changes nothing. */
    public boolean paid() {
        if (status == Status.PAID || status == Status.ACTIVATED) return false;
        ifThrow(() -> status != Status.PENDING, InvoicingProblem.IllegalTransition.toException(id, status, Status.PAID));
        status = Status.PAID;
        paidAt = Instant.now();
        return true;
    }

    /** The subscription exists. */
    public void activated() {
        if (status == Status.ACTIVATED) return;
        ifThrow(() -> status != Status.PAID, InvoicingProblem.IllegalTransition.toException(id, status, Status.ACTIVATED));
        status = Status.ACTIVATED;
        activatedAt = Instant.now();
        lastError = null;
    }

    /**
     * The subscription could not be created. A transient failure is retried; a refusal (e.g. an overlapping
     * subscription) waits for the agency at once.
     */
    public void activationFailed(String error, boolean transientFailure) {
        ifThrow(() -> status != Status.PAID, InvoicingProblem.IllegalTransition.toException(id, status, "activation failed"));
        attempts = transientFailure ? attempts + 1 : MAX_ATTEMPTS;
        lastError = error;
    }

    /** Whether the activation should be attempted (again). */
    public boolean awaitsActivation() {
        return status == Status.PAID && attempts < MAX_ATTEMPTS;
    }

    /** The checkout was abandoned. Ignored once paid. */
    public void expired() {
        if (status == Status.PENDING) status = Status.EXPIRED;
    }

    /** The payment was refused (asynchronous payment methods). Ignored once paid. */
    public void failed() {
        if (status == Status.PENDING) status = Status.FAILED;
    }
}
