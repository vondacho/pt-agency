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
 * A subscription or pass bought online by a customer, or a session booked in a free slot of the coach
 * ({@code appointment}: the slot held for them in pta-booking, in a {@code format}).
 * <p>
 * A physical product ({@code product}) is ACTIVATED once paid: it then waits at the studio until handed over.
 * A digital product ({@code digital}) or a pack of exercises ({@code pack}) is then the customer's to open, for good.
 * A {@code gift} (pta-customer's: a subscription or a pass offered to an e-mail address) is ACTIVATED once its link left;
 * its {@code customer} is who pays, not who gets it.
 * <p>
 * PENDING (checkout open) → PAID → ACTIVATED (the subscription exists in pta-customer, or the appointment is booked);
 * PENDING → EXPIRED (checkout abandoned) or FAILED (payment refused); PAID or ACTIVATED → REFUNDED (what was paid cannot be
 * given, or was paid twice, or the gift was not used); ACTIVATED → PAID, to be refunded (the session was cancelled in time)
 * → REFUNDED.
 * A PAID order is never given up: it is activated again later, less and less often, or refunded once it is known that it
 * never will be ({@code refunding}), as long as it takes. Those given up before that rule are set aside, for the agency.
 */
@Getter
@Accessors(fluent = true)
public class Order {

    public enum Status {
        PENDING, PAID, ACTIVATED, EXPIRED, FAILED, REFUNDED
    }

    /** Failed attempts, one after the other, after which an order is tried less and less often. */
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
    /** For a session booked in a free slot: the held session (pta-booking) and its format. */
    private UUID appointment;
    private String format;
    private Instant refundedAt;
    /** The connected account the order is charged on; {@code null}: the platform's own account. */
    private String merchantAccount;
    /** The platform's fee on a connected account, in the currency's minor unit. */
    private long applicationFee;
    /**
     * For what another business bought: that business (its slug). The order's {@code customer} then stands for it
     * ({@link #businessAsCustomer}); a pack of exercises (a licence) is its {@code article}, a product or a digital
     * product is one as for a customer.
     */
    private String buyer;
    /** For a programme bought by a customer: the template (pta-training's) their own copy is made of, once paid. */
    private UUID program;
    /** For a pack of exercises bought by a customer: the pack (pta-training's) they open in their account, once paid. */
    private UUID pack;
    /** A digital product: its files and links are opened in the customer's account, once paid. */
    private boolean digital;
    /** A physical product, collected at the studio: when it was handed over, null until then. */
    private boolean product;
    private Instant handedOverAt;
    /** The gift (pta-customer's) it pays for: its link leaves once paid. */
    private UUID gift;
    /** The last activation, or refund, that failed; null if none did. */
    private Instant attemptedAt;
    /** What was paid will not be given: the payment is to be given back, {@code lastError} says why. */
    private boolean refunding;
    /** Given up before paid orders were tried for as long as it takes: left to the agency, neither tried nor refunded. */
    private boolean setAside;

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

    /** The appointment of an order for a session, as stored. */
    public Order appointment(UUID session, String format, Instant refundedAt) {
        this.appointment = session;
        this.format = format;
        this.refundedAt = refundedAt;
        return this;
    }

    /** Whom the order pays: a business's connected account (with the platform's fee), or the platform's own (null). */
    public Order payTo(String account, long fee) {
        ifThrow(() -> fee < 0 || fee >= amount || (account == null && fee > 0), InvoicingProblem.AmountInvalid.toException(fee));
        this.merchantAccount = account;
        this.applicationFee = fee;
        return this;
    }

    /** A new order for a session in a slot held for the customer, waiting for its checkout. */
    public static Order forAppointment(UUID customer, UUID article, String name, long amount, String currency,
                                       LocalDate day, UUID session, String format) {
        return open(customer, article, name, amount, currency, day).appointment(session, format, null);
    }

    public boolean isAppointment() {
        return appointment != null;
    }

    /** The customer a coach or a staff member paying for a gift stands as: a name-based UUID of their account. */
    public static UUID accountAsCustomer(String account) {
        return UUID.nameUUIDFromBytes(("account:" + account).getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    /** The gift an order pays for (as stored, or once known) and its last failed activation. */
    public Order gift(UUID gift, Instant attemptedAt) {
        this.gift = gift;
        this.attemptedAt = attemptedAt;
        return this;
    }

    public boolean isGift() {
        return gift != null;
    }

    /** The business that bought it, as stored; null: a customer. */
    public Order licence(String buyer) {
        this.buyer = buyer;
        return this;
    }

    /** A new order for a pack of exercises the business {@code buyer} buys, waiting for its checkout. */
    public static Order forLicence(String buyer, UUID pack, String title, long amount, String currency) {
        ifNullThrow(buyer, CommonProblem.AttributeNotNull.toException("Order.buyer"));
        return open(businessAsCustomer(buyer), pack, title, amount, currency, LocalDate.now()).licence(buyer);
    }

    /** The customer a business buying a pack stands as: a name-based UUID of its slug, the same for each order. */
    public static UUID businessAsCustomer(String business) {
        return UUID.nameUUIDFromBytes(("business:" + business).getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    /** A pack of exercises another business buys: pta-training grants it. */
    public boolean isLicence() {
        return buyer != null && !product && !digital;
    }

    /** A new order for a product or a digital product the business {@code buyer} buys, waiting for its checkout. */
    public static Order forBusiness(String buyer, UUID article, String name, long amount, String currency, boolean digital) {
        ifNullThrow(buyer, CommonProblem.AttributeNotNull.toException("Order.buyer"));
        return open(businessAsCustomer(buyer), article, name, amount, currency, LocalDate.now()).licence(buyer)
                .digital(digital).product(!digital, null);
    }

    /** The programme template an order sells (as stored, or once the article is known). */
    public Order program(UUID template) {
        this.program = template;
        return this;
    }

    public boolean isProgram() {
        return program != null;
    }

    /** The pack of exercises an order sells to a customer (as stored, or once the article is known). */
    public Order pack(UUID pack) {
        this.pack = pack;
        return this;
    }

    public boolean isPack() {
        return pack != null;
    }

    /** The order of a digital product, as stored or once the article is known. */
    public Order digital(boolean digital) {
        this.digital = digital;
        return this;
    }

    public boolean isDigital() {
        return digital;
    }

    /** The order of a physical product, as stored or once the article is known. */
    public Order product(boolean product, Instant handedOverAt) {
        this.product = product;
        this.handedOverAt = handedOverAt;
        return this;
    }

    public boolean isProduct() {
        return product;
    }

    /** Whether the customer still has to collect their product. */
    public boolean toCollect() {
        return product && status == Status.ACTIVATED && handedOverAt == null;
    }

    /** The product was handed over at the studio. Idempotent. */
    public void handedOver() {
        ifThrow(() -> !product || status != Status.ACTIVATED, InvoicingProblem.NothingToCollect.toException(id));
        if (handedOverAt == null) handedOverAt = Instant.now();
    }

    /** The payment was given back. Idempotent; only a paid order can be refunded. */
    public boolean refunded() {
        if (status == Status.REFUNDED) return false;
        ifThrow(() -> status != Status.PAID && status != Status.ACTIVATED,
                InvoicingProblem.IllegalTransition.toException(id, status, Status.REFUNDED));
        status = Status.REFUNDED;
        refundedAt = Instant.now();
        return true;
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

    /** Payment received. Idempotent: a payment notified again changes nothing, refunded since or not. */
    public boolean paid() {
        if (status == Status.PAID || status == Status.ACTIVATED || status == Status.REFUNDED) return false;
        ifThrow(() -> status != Status.PENDING, InvoicingProblem.IllegalTransition.toException(id, status, Status.PAID));
        status = Status.PAID;
        paidAt = Instant.now();
        return true;
    }

    /** Whether its payment is to be given back, and whether it was set aside; as stored. */
    public Order waiting(boolean refunding, boolean setAside) {
        this.refunding = refunding;
        this.setAside = setAside;
        return this;
    }

    /** What is theirs for good, never paid twice: a digital product, or a pack of exercises (a customer's or a business's). */
    public boolean isForGood() {
        return digital || isPack() || isLicence();
    }

    /** Whether the order sells for good what {@code other} does, to the same buyer, and stands (paid, not to be refunded). */
    public boolean givesAlready(Order other) {
        return isForGood() && other.isForGood() && !id.equals(other.id) && customer.equals(other.customer) && article.equals(other.article)
                && (status == Status.ACTIVATED || awaitsActivation());
    }

    /** Whether its payment was received before the other's. */
    public boolean paidBefore(Order other) {
        var order = paidAt.compareTo(other.paidAt);
        return order < 0 || order == 0 && id.compareTo(other.id) < 0;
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
     * What was paid could not be given. A transient failure is tried again; after a refusal (e.g. an overlapping
     * subscription) the payment is to be given back.
     */
    public void activationFailed(String error, boolean transientFailure) {
        ifThrow(() -> status != Status.PAID, InvoicingProblem.IllegalTransition.toException(id, status, "activation failed"));
        if (!transientFailure) {
            toRefund(error);
            return;
        }
        attempts++;
        attemptedAt = Instant.now();
        lastError = error;
    }

    /** What was paid will not be given, for {@code reason}: its payment is to be given back, as soon as possible. */
    public void toRefund(String reason) {
        ifThrow(() -> status != Status.PAID, InvoicingProblem.IllegalTransition.toException(id, status, "to refund"));
        if (refunding) return;
        refunding = true;
        attempts = 0;
        attemptedAt = null;
        lastError = reason;
    }

    /** What was given was cancelled in time: the payment is to be given back, as {@link #toRefund} says. Idempotent. */
    public void cancelled(String reason) {
        if (status == Status.REFUNDED) return;
        ifThrow(() -> status != Status.PAID && status != Status.ACTIVATED,
                InvoicingProblem.IllegalTransition.toException(id, status, "cancelled"));
        // paid, and no longer given
        status = Status.PAID;
        setAside = false;
        toRefund(reason);
    }

    /** The payment could not be given back yet. */
    public void refundFailed() {
        ifThrow(() -> !awaitsRefund(), InvoicingProblem.IllegalTransition.toException(id, status, "refund failed"));
        attempts++;
        attemptedAt = Instant.now();
    }

    /** Whether what was paid is still to be given. */
    public boolean awaitsActivation() {
        return status == Status.PAID && !refunding && !setAside;
    }

    /** Whether the payment is still to be given back. */
    public boolean awaitsRefund() {
        return status == Status.PAID && refunding && !setAside;
    }

    /**
     * Whether the next attempt, to give or to refund, is due: at once at first; past {@link #MAX_ATTEMPTS}, less and less
     * often, each hour at the least.
     */
    public boolean activationDue(Instant now) {
        if (!awaitsActivation() && !awaitsRefund()) return false;
        if (attempts < MAX_ATTEMPTS || attemptedAt == null) return true;
        var wait = Math.min(60, 1L << Math.min(6, attempts - MAX_ATTEMPTS + 1));
        return !now.isBefore(attemptedAt.plus(java.time.Duration.ofMinutes(wait)));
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
