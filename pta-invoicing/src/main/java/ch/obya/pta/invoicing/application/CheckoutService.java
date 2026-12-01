package ch.obya.pta.invoicing.application;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.jboss.logging.Logger;

import io.quarkus.scheduler.Scheduled;
import io.smallrye.mutiny.Multi;
import io.smallrye.mutiny.Uni;

import ch.obya.pta.invoicing.application.PaymentGateway.Outcome;
import ch.obya.pta.invoicing.domain.InvoicingProblem;
import ch.obya.pta.invoicing.domain.Order;

/**
 * Buying a subscription or a pass online: the checkout, its outcome as notified by the payment provider (or asked
 * when the customer comes back), and the activation of the subscription in pta-customer.
 */
@ApplicationScoped
public class CheckoutService {

    private static final Logger LOG = Logger.getLogger(CheckoutService.class);

    /** A subscription bought online starts at the latest this many days ahead. */
    public static final int MAX_DAYS_AHEAD = 60;

    /** Replaced by the order's id in the return URLs. */
    public static final String ORDER_PLACEHOLDER = "{order}";

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH);
    /** "Starts on" in the checkout's language. */
    private static final java.util.Map<String, String> STARTS = java.util.Map.of(
            "en", "Starts on %s", "fr", "Début le %s", "de", "Beginn am %s", "es", "Empieza el %s", "pt", "Início a %s");
    /** A change that lost against a concurrent one (webhook and reconciliation at once) is read again and redone. */
    private static final int CONFLICT_RETRIES = 3;

    @Inject
    PaymentGateway gateway;

    @Inject
    Catalogue catalogue;

    @Inject
    CustomerAccounts customers;

    @Inject
    OrderRepository orders;

    @ConfigProperty(name = "pta.payment.currency")
    String currency;

    @ConfigProperty(name = "pta.payment.checkout-expiry")
    Duration expiry;

    public boolean available() {
        return gateway.available();
    }

    /**
     * Opens a checkout for the customer to buy the article, starting on {@code start} (default today). The price
     * is the catalogue's, in the instance's currency. {@value #ORDER_PLACEHOLDER} in the return URLs is replaced by the
     * order's id; the checkout speaks the customer's {@code language} when given.
     */
    public Uni<Order> checkout(UUID customer, UUID article, LocalDate start, String successUrl, String cancelUrl,
                               String language) {
        var lang = language == null ? null : language.toLowerCase(Locale.ROOT);
        var checkoutLanguage = lang != null && STARTS.containsKey(lang) ? lang : null;
        if (!gateway.available()) {
            return Uni.createFrom().failure(InvoicingProblem.PaymentUnavailable.toException().get());
        }
        var today = LocalDate.now();
        var from = start != null ? start : today;
        if (from.isBefore(today) || from.isAfter(today.plusDays(MAX_DAYS_AHEAD))) {
            return Uni.createFrom().failure(InvoicingProblem.StartDateInvalid.toException(from, today.plusDays(MAX_DAYS_AHEAD)).get());
        }
        return catalogue.article(article)
                .invoke(a -> {
                    if (!a.offered()) throw InvoicingProblem.NotForSale.toException(a.name(), "not on sale").get();
                    if (a.price() == null || a.price() <= 0) throw InvoicingProblem.NotForSale.toException(a.name(), "no price").get();
                })
                .call(a -> customers.heldUntil(customer, article, from).invoke(held -> held.ifPresent(until -> {
                    throw InvoicingProblem.AlreadyHeld.toException(a.name(), DAY.format(until)).get();
                })))
                .map(a -> Order.open(customer, article, a.name(), Math.round(a.price() * 100), currency, from))
                .call(orders::save)
                .call(order -> customers.email(customer).onFailure().recoverWithItem(Optional.empty())
                        .flatMap(email -> gateway.createCheckout(order, email.orElse(null), checkoutLanguage,
                                STARTS.get(checkoutLanguage == null ? "en" : checkoutLanguage).formatted(order.startDate()),
                                successUrl.replace(ORDER_PLACEHOLDER, order.id().toString()),
                                cancelUrl.replace(ORDER_PLACEHOLDER, order.id().toString()),
                                Instant.now().plus(expiry)))
                        .invoke(c -> order.checkout(c.session(), c.url()))
                        .onFailure().call(f -> {
                            order.failed(); // no checkout: nothing can be paid
                            return orders.save(order);
                        })
                        .call(c -> orders.save(order)));
    }

    /**
     * Handles a notification of the payment provider. Notifications about unknown checkouts (e.g. of other
     * applications on the same account) are ignored.
     */
    public Uni<Void> onNotification(String payload, String signature) {
        var notification = gateway.parse(payload, signature);
        if (notification == null) {
            return Uni.createFrom().voidItem();
        }
        return settle(notification.session(), notification.outcome()).replaceWithVoid();
    }

    /**
     * The customer's order. A checkout still open is reconciled with the provider first: the customer may be back
     * before the notification.
     */
    public Uni<Order> order(UUID id, UUID customer) {
        return orders.findOne(id)
                .onItem().ifNull().failWith(InvoicingProblem.NoOrder.toException(id))
                .invoke(o -> {
                    if (customer != null && !o.customer().equals(customer)) throw InvoicingProblem.NoOrder.toException(id).get();
                })
                .flatMap(o -> o.status() != Order.Status.PENDING || o.checkoutSession() == null
                        ? Uni.createFrom().item(o)
                        : gateway.outcomeOf(o.checkoutSession())
                                .flatMap(outcome -> outcome == Outcome.OPEN ? Uni.createFrom().item(o) : settle(o.checkoutSession(), outcome))
                                .onFailure().recoverWithItem(o));
    }

    public Uni<List<Order>> ordersOf(UUID customer) {
        return orders.findByCustomer(customer);
    }

    public Uni<List<Order>> ordersIn(Order.Status status) {
        return orders.findByStatus(status);
    }

    /** Applies the checkout's outcome, then activates the subscription once paid; null for an unknown checkout. */
    Uni<Order> settle(String session, Outcome outcome) {
        return orders.findBySession(session)
                        .onItem().ifNotNull().call(order -> {
                            switch (outcome) {
                                case PAID -> order.paid();
                                case EXPIRED -> order.expired();
                                case FAILED -> order.failed();
                                case OPEN -> {
                                }
                            }
                            return orders.save(order);
                        })
                .onFailure(CheckoutService::conflict).retry().atMost(CONFLICT_RETRIES)
                .onItem().ifNotNull().transformToUni(order -> order.awaitsActivation() ? activate(order) : Uni.createFrom().item(order));
    }

    /** Creates the subscription in pta-customer; on failure, the error is kept for a later attempt. */
    Uni<Order> activate(Order order) {
        return customers.purchase(order.customer(), order.article(), order.startDate(), order.id())
                .flatMap(activation -> orders.findOne(order.id()).call(fresh -> {
                    if (!fresh.awaitsActivation()) return Uni.createFrom().item(fresh);
                    if (activation instanceof CustomerAccounts.Activation.Failed failed) {
                        LOG.warnf("order %s: activation failed (%s)", fresh.id(), failed.error());
                        fresh.activationFailed(failed.error(), failed.transientFailure());
                    } else {
                        fresh.activated();
                    }
                    return orders.save(fresh);
                }).onFailure(CheckoutService::conflict).retry().atMost(CONFLICT_RETRIES));
    }

    /** Activates again the paid orders whose activation failed for a transient reason. */
    @Scheduled(every = "${pta.activation.retry-every}", concurrentExecution = Scheduled.ConcurrentExecution.SKIP)
    public Uni<Void> retryActivations() {
        return ordersIn(Order.Status.PAID)
                .onItem().transformToMulti(list -> Multi.createFrom().iterable(list))
                .filter(Order::awaitsActivation)
                .onItem().transformToUniAndConcatenate(this::activate)
                .collect().asList()
                .replaceWithVoid();
    }

    private static boolean conflict(Throwable f) {
        return f instanceof ch.obya.pta.common.domain.util.Problem.Exception p
                && InvoicingProblem.ConcurrentModification.name().equals(p.code());
    }
}
