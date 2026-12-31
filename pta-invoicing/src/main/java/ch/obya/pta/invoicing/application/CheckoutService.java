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

import ch.obya.pta.common.tenant.TenantId;
import ch.obya.pta.common.tenant.Tenants;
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
    private static final String PAID_TWICE = "already theirs, for good: paid twice";

    @Inject
    Tenants tenants;

    @Inject
    PaymentGateway gateway;

    @Inject
    Catalogue catalogue;

    @Inject
    CustomerAccounts customers;

    @Inject
    OrderRepository orders;

    @Inject
    Appointments appointments;

    @Inject
    PaymentAccounts accounts;

    @Inject
    Licences licences;

    @Inject
    Programmes programmes;

    @Inject
    Gifts gifts;

    @Inject
    ch.obya.pta.common.tenant.TenantContext tenant;

    /** What a product's checkout says, in its language. */
    private static final java.util.Map<String, String> COLLECT = java.util.Map.of(
            "en", "To collect at the studio", "fr", "À retirer au studio", "de", "Im Studio abzuholen",
            "es", "Para recoger en el estudio", "pt", "Para levantar no estúdio");

    /** What the checkout of a digital product or a pack of exercises says, in its language. */
    private static final java.util.Map<String, String> OPEN_ONLINE = java.util.Map.of(
            "en", "To open in your account, for good", "fr", "À ouvrir dans votre compte, pour de bon",
            "de", "In Ihrem Konto zu öffnen, auf Dauer", "es", "Para abrir en tu cuenta, para siempre",
            "pt", "Para abrir na sua conta, para sempre");

    /** What the checkout of a digital product a business buys says, in its language. */
    private static final java.util.Map<String, String> OPEN_IN_OFFICE = java.util.Map.of(
            "en", "To open in your back office, for good", "fr", "À ouvrir dans votre back-office, pour de bon",
            "de", "In Ihrem Büro zu öffnen, auf Dauer", "es", "Para abrir en tu oficina, para siempre",
            "pt", "Para abrir no seu escritório, para sempre");

    /** What a gift's checkout says, in its language: not to whom. */
    private static final java.util.Map<String, String> GIFT = java.util.Map.of(
            "en", "A gift: its link leaves by e-mail once paid", "fr", "Un cadeau : son lien part par e-mail une fois payé",
            "de", "Ein Geschenk: Der Link wird nach der Zahlung per E-Mail verschickt",
            "es", "Un regalo: su enlace sale por correo una vez pagado", "pt", "Um presente: a ligação segue por e-mail depois de pago");

    /** What a pack's checkout says, in its language. */
    private static final java.util.Map<String, String> LICENCE = java.util.Map.of(
            "en", "Exercises for your library, for good", "fr", "Des exercices pour votre bibliothèque, pour de bon",
            "de", "Übungen für Ihre Bibliothek, auf Dauer", "es", "Ejercicios para tu biblioteca, para siempre",
            "pt", "Exercícios para a sua biblioteca, para sempre");

    @ConfigProperty(name = "pta.payment.checkout-expiry")
    Duration expiry;

    /** Whether the business's customers can pay online: the provider configured, the business's account ready. */
    public Uni<Boolean> available() {
        return accounts.available();
    }

    /**
     * Opens a checkout for the customer to buy the article, starting on {@code start} (default today). The price
     * is the catalogue's, in the business's currency, paid to the business's account. {@value #ORDER_PLACEHOLDER} in the return URLs is replaced by the
     * order's id; the checkout speaks the customer's {@code language} when given.
     */
    public Uni<Order> checkout(UUID customer, UUID article, LocalDate start, String successUrl, String cancelUrl,
                               String language) {
        var lang = language == null ? null : language.toLowerCase(Locale.ROOT);
        var checkoutLanguage = lang != null && STARTS.containsKey(lang) ? lang : null;
        var today = LocalDate.now();
        var from = start != null ? start : today;
        if (from.isBefore(today) || from.isAfter(today.plusDays(MAX_DAYS_AHEAD))) {
            return Uni.createFrom().failure(InvoicingProblem.StartDateInvalid.toException(from, today.plusDays(MAX_DAYS_AHEAD)).get());
        }
        return customers.open(customer).flatMap(x -> accounts.payee()).flatMap(payee -> accounts.currency().flatMap(currency -> catalogue.article(article)
                .invoke(a -> {
                    if (!a.offered()) throw InvoicingProblem.NotForSale.toException(a.name(), "not on sale").get();
                    if (a.price() == null || a.price() <= 0) throw InvoicingProblem.NotForSale.toException(a.name(), "no price").get();
                    if (a.digital() && a.empty()) throw InvoicingProblem.NotForSale.toException(a.name(), "nothing to open yet").get();
                    if (a.soldOut()) throw InvoicingProblem.SoldOut.toException(a.name()).get();
                })
                // theirs for good: never paid twice
                .call(a -> !a.forGood() ? Uni.createFrom().voidItem() : orders.findByCustomer(customer).invoke(l -> {
                    if (l.stream().anyMatch(o -> o.article().equals(article) && (o.status() == Order.Status.PAID || o.status() == Order.Status.ACTIVATED))) {
                        throw InvoicingProblem.AlreadyBought.toException(a.name()).get();
                    }
                }))
                // a programme or a product is not a subscription: bought whatever they hold
                .call(a -> a.program() != null || a.product() || a.forGood() ? Uni.createFrom().voidItem() : customers.eligibility(customer, article, from).invoke(e -> {
                    if (e.possible()) return;
                    if (e.trialTaken()) throw InvoicingProblem.TrialForNewcomers.toException(a.name()).get();
                    if (e.heldUntil() != null) throw InvoicingProblem.AlreadyHeld.toException(a.name(), DAY.format(e.heldUntil())).get();
                }))
                .map(a -> {
                    var order = Order.open(customer, article, a.name(), Math.round(a.price() * 100), currency, from).program(a.program())
                            .product(a.product(), null).pack(a.pack()).digital(a.digital());
                    return order.payTo(payee.account(), payee.fee(order.amount()));
                })
                .call(orders::save)
                .call(order -> customers.email(customer).onFailure().recoverWithItem(Optional.empty())
                        .flatMap(email -> gateway.createCheckout(order, email.orElse(null), checkoutLanguage,
                                order.isProduct() ? COLLECT.get(checkoutLanguage == null ? "en" : checkoutLanguage)
                                        : order.isPack() || order.isDigital() ? OPEN_ONLINE.get(checkoutLanguage == null ? "en" : checkoutLanguage)
                                        : STARTS.get(checkoutLanguage == null ? "en" : checkoutLanguage).formatted(order.startDate()),
                                successUrl.replace(ORDER_PLACEHOLDER, order.id().toString()),
                                cancelUrl.replace(ORDER_PLACEHOLDER, order.id().toString()),
                                Instant.now().plus(expiry)))
                        .invoke(c -> order.checkout(c.session(), c.url()))
                        .onFailure().call(f -> {
                            order.failed(); // no checkout: nothing can be paid
                            return orders.save(order);
                        })
                        .call(c -> orders.save(order)))));
    }

    /**
     * Opens a checkout for a session in a slot held for the customer in pta-booking ({@code session}, on {@code day},
     * in {@code format}): its price is the service's in that format. Booked once paid.
     */
    public Uni<Order> checkoutAppointment(UUID customer, UUID article, String format, UUID session, LocalDate day,
                                          String successUrl, String cancelUrl, String language) {
        var lang = language == null ? null : language.toLowerCase(Locale.ROOT);
        var checkoutLanguage = lang != null && STARTS.containsKey(lang) ? lang : null;
        return customers.open(customer).flatMap(x -> accounts.payee()).flatMap(payee -> accounts.currency().flatMap(currency -> catalogue.article(article)
                .map(a -> {
                    var price = a.priceIn(format);
                    if (price == null || price <= 0) throw InvoicingProblem.NotForSale.toException(a.name(), "not offered " + format).get();
                    var order = Order.forAppointment(customer, article, a.name(), Math.round(price * 100), currency, day, session, format);
                    return order.payTo(payee.account(), payee.fee(order.amount()));
                })
                .call(orders::save)
                .call(order -> customers.email(customer).onFailure().recoverWithItem(Optional.empty())
                        .flatMap(email -> gateway.createCheckout(order, email.orElse(null), checkoutLanguage,
                                STARTS.get(checkoutLanguage == null ? "en" : checkoutLanguage).formatted(order.startDate()),
                                successUrl.replace(ORDER_PLACEHOLDER, order.id().toString()),
                                cancelUrl.replace(ORDER_PLACEHOLDER, order.id().toString()),
                                Instant.now().plus(expiry)))
                        .invoke(c -> order.checkout(c.session(), c.url()))
                        .onFailure().call(f -> {
                            order.failed();
                            return orders.save(order).call(() -> appointments.release(session, customer));
                        })
                        .call(c -> orders.save(order)))));
    }

    /**
     * Opens a checkout for the business {@code buyer} to buy a pack of exercises of the current business (the seller):
     * its price, in the seller's currency, paid to the seller's account with the platform's fee. Granted once paid.
     * {@code email} pre-fills the buyer's address.
     */
    public Uni<Order> checkoutLicence(String buyer, UUID pack, String email, String successUrl, String cancelUrl, String language) {
        var lang = language == null ? null : language.toLowerCase(Locale.ROOT);
        var checkoutLanguage = lang != null && LICENCE.containsKey(lang) ? lang : null;
        var seller = tenant.current().value();
        return accounts.notDemo(buyer).flatMap(x -> accounts.payee()).flatMap(payee -> accounts.currency().flatMap(currency -> licences.pack(pack)
                .invoke(p -> {
                    if (!seller.equals(p.seller())) throw InvoicingProblem.UnknownPack.toException(pack).get();
                    if (seller.equals(buyer)) throw InvoicingProblem.PackNotOffered.toException(pack, "it is the business's own").get();
                    if (!p.published()) throw InvoicingProblem.PackNotOffered.toException(pack, "not published").get();
                    if (p.price() == null || p.price().signum() <= 0) throw InvoicingProblem.PackNotOffered.toException(pack, "no price").get();
                    if (!currency.equalsIgnoreCase(p.currency())) {
                        throw InvoicingProblem.PackNotOffered.toException(pack, "priced in " + p.currency() + ", the business is paid in " + currency).get();
                    }
                })
                .call(p -> licences.holds(buyer, pack).invoke(held -> {
                    if (held) throw InvoicingProblem.PackHeld.toException(buyer, p.titleIn(checkoutLanguage == null ? "en" : checkoutLanguage)).get();
                }))
                .map(p -> {
                    var order = Order.forLicence(buyer, pack, p.titleIn(checkoutLanguage == null ? "en" : checkoutLanguage),
                            p.price().movePointRight(2).longValueExact(), currency);
                    return order.payTo(payee.account(), payee.fee(order.amount()));
                })
                .call(orders::save)
                .call(order -> gateway.createCheckout(order, email, checkoutLanguage,
                                LICENCE.get(checkoutLanguage == null ? "en" : checkoutLanguage),
                                successUrl.replace(ORDER_PLACEHOLDER, order.id().toString()),
                                cancelUrl.replace(ORDER_PLACEHOLDER, order.id().toString()),
                                Instant.now().plus(expiry))
                        .invoke(c -> order.checkout(c.session(), c.url()))
                        .onFailure().call(f -> {
                            order.failed();
                            return orders.save(order);
                        })
                        .call(c -> orders.save(order)))));
    }

    /**
     * Opens a checkout for the business {@code buyer} to buy a product or a digital product of the current business
     * (the seller): its price for businesses, paid to the seller's account with the platform's fee. A product is then
     * collected at the seller's studio; a digital one is bought once. {@code email} pre-fills the buyer's address.
     */
    public Uni<Order> checkoutBusiness(String buyer, UUID article, String email, String successUrl, String cancelUrl, String language) {
        var lang = language == null ? null : language.toLowerCase(Locale.ROOT);
        var checkoutLanguage = lang != null && COLLECT.containsKey(lang) ? lang : null;
        var said = checkoutLanguage == null ? "en" : checkoutLanguage;
        var seller = tenant.current().value();
        return accounts.notDemo(buyer).flatMap(x -> accounts.payee()).flatMap(payee -> accounts.currency().flatMap(currency -> catalogue.article(article)
                .invoke(a -> {
                    if (seller.equals(buyer)) throw InvoicingProblem.NotForBusinesses.toException(a.name(), "it is the business's own").get();
                    if (a.businessPrice() == null || a.businessPrice() <= 0) throw InvoicingProblem.NotForBusinesses.toException(a.name(), "not on sale").get();
                    if (a.digital() && a.empty()) throw InvoicingProblem.NotForBusinesses.toException(a.name(), "nothing to open yet").get();
                    if (a.soldOut()) throw InvoicingProblem.SoldOut.toException(a.name()).get();
                })
                .call(a -> !a.digital() ? Uni.createFrom().voidItem() : orders.findByCustomer(Order.businessAsCustomer(buyer)).invoke(l -> {
                    if (l.stream().anyMatch(o -> o.article().equals(article) && (o.status() == Order.Status.PAID || o.status() == Order.Status.ACTIVATED))) {
                        throw InvoicingProblem.BusinessHolds.toException(buyer, a.name()).get();
                    }
                }))
                .map(a -> {
                    var order = Order.forBusiness(buyer, article, a.name(), Math.round(a.businessPrice() * 100), currency, a.digital());
                    return order.payTo(payee.account(), payee.fee(order.amount()));
                })
                .call(orders::save)
                .call(order -> gateway.createCheckout(order, email, checkoutLanguage,
                                (order.isDigital() ? OPEN_IN_OFFICE : COLLECT).get(said),
                                successUrl.replace(ORDER_PLACEHOLDER, order.id().toString()),
                                cancelUrl.replace(ORDER_PLACEHOLDER, order.id().toString()),
                                Instant.now().plus(expiry))
                        .invoke(c -> order.checkout(c.session(), c.url()))
                        .onFailure().call(f -> {
                            order.failed();
                            return orders.save(order);
                        })
                        .call(c -> orders.save(order)))));
    }

    /**
     * Opens a checkout for {@code giver} to pay the gift they offer: its article's price today, whatever they hold
     * themselves. The one still open for it is returned rather than another, so that it is not paid twice. {@code email}
     * pre-fills the address of a coach or a staff member; a customer's is known.
     */
    public Uni<Order> checkoutGift(UUID giftId, String giver, String email, String successUrl, String cancelUrl, String language) {
        var lang = language == null ? null : language.toLowerCase(Locale.ROOT);
        var checkoutLanguage = lang != null && GIFT.containsKey(lang) ? lang : null;
        return gifts.gift(giftId).invoke(g -> {
            if (!g.giver().equals(giver)) throw InvoicingProblem.UnknownGift.toException(giftId).get();
            if (g.free()) throw InvoicingProblem.GiftNotPayable.toException("it is free").get();
        }).flatMap(g -> openFor(g).flatMap(open -> {
            if (open != null) return Uni.createFrom().item(open);
            if (!g.unpaid()) throw InvoicingProblem.GiftNotPayable.toException("it is paid already, or cancelled").get();
            return (g.customer() ? customers.open(UUID.fromString(giver)) : Uni.createFrom().voidItem())
                    .flatMap(x -> newCheckout(g, email, successUrl, cancelUrl, checkoutLanguage));
        }));
    }

    /** The gift's checkout still open, if any: null otherwise. Refused when it turns out to be paid. */
    private Uni<Order> openFor(Gifts.Gift gift) {
        return orders.findByCustomer(gift.payer())
                .map(l -> l.stream().filter(o -> gift.id().equals(o.gift())).toList())
                .flatMap(l -> Multi.createFrom().iterable(l)
                        .onItem().transformToUniAndConcatenate(o -> order(o.id(), null))
                        .collect().asList())
                .map(l -> {
                    if (l.stream().anyMatch(o -> o.status() == Order.Status.PAID || o.status() == Order.Status.ACTIVATED)) {
                        throw InvoicingProblem.GiftNotPayable.toException("it is paid already").get();
                    }
                    return l.stream().filter(o -> o.status() == Order.Status.PENDING && o.checkoutUrl() != null).findFirst().orElse(null);
                });
    }

    private Uni<Order> newCheckout(Gifts.Gift gift, String email, String successUrl, String cancelUrl, String checkoutLanguage) {
        return accounts.payee().flatMap(payee -> accounts.currency().flatMap(currency -> catalogue.article(gift.article())
                .map(a -> {
                    if (!a.offered()) throw InvoicingProblem.NotForSale.toException(a.name(), "not on sale").get();
                    if (a.price() == null || a.price() <= 0) throw InvoicingProblem.NotForSale.toException(a.name(), "no price").get();
                    return Order.open(gift.payer(), gift.article(), a.name(), Math.round(a.price() * 100), currency, LocalDate.now())
                            .gift(gift.id(), null);
                })
                .map(order -> order.payTo(payee.account(), payee.fee(order.amount())))
                .call(orders::save)
                .call(order -> (gift.customer() ? customers.email(order.customer()).onFailure().recoverWithItem(Optional.empty())
                                : Uni.createFrom().item(Optional.ofNullable(email)))
                        .flatMap(address -> gateway.createCheckout(order, address.orElse(null), checkoutLanguage,
                                GIFT.get(checkoutLanguage == null ? "en" : checkoutLanguage),
                                successUrl.replace(ORDER_PLACEHOLDER, order.id().toString()),
                                cancelUrl.replace(ORDER_PLACEHOLDER, order.id().toString()),
                                Instant.now().plus(expiry)))
                        .invoke(c -> order.checkout(c.session(), c.url()))
                        .onFailure().call(f -> {
                            order.failed();
                            return orders.save(order);
                        })
                        .call(c -> orders.save(order)))));
    }

    /** The orders of gifts that were paid, refunded since or not, the latest first. */
    public Uni<List<Order>> giftOrders() {
        return orders.findGifts();
    }

    /**
     * Cancels the gift the order paid for, then gives the payment back: refused once it was used or has expired. To be
     * asked again when the payment provider failed in between: idempotent.
     */
    public Uni<Order> refundGift(UUID orderId) {
        return orders.findOne(orderId)
                .onItem().ifNull().failWith(InvoicingProblem.NoOrder.toException(orderId))
                .flatMap(order -> {
                    if (!order.isGift()) throw InvoicingProblem.NoOrder.toException(orderId).get();
                    if (order.status() == Order.Status.REFUNDED) return Uni.createFrom().item(order);
                    if (order.status() != Order.Status.PAID && order.status() != Order.Status.ACTIVATED) {
                        throw InvoicingProblem.IllegalTransition.toException(orderId, order.status(), Order.Status.REFUNDED).get();
                    }
                    return gifts.gift(order.gift())
                            // paid with another order: that one's gift, which stays
                            .flatMap(g -> g.payment() != null && !g.payment().equals(orderId.toString())
                                    ? Uni.createFrom().voidItem() : gifts.cancel(g.id()))
                            // removed, never paid as far as it knew: it was never sent
                            .onFailure(f -> is(f, InvoicingProblem.UnknownGift)).recoverWithNull()
                            .flatMap(x -> refund(orderId));
                });
    }

    /** The products and digital products the business {@code buyer} paid for, whoever sold them, the latest first. */
    public Uni<List<OrderRepository.Paid>> boughtByBusiness(String buyer) {
        return orders.paidBy(Order.businessAsCustomer(buyer))
                .map(l -> l.stream().filter(p -> (p.order().isProduct() || p.order().isDigital()) && !p.order().refunding()).toList());
    }

    /**
     * Gives back the payment of a paid order (what it paid for was cancelled in time, or cannot be given): idempotent.
     */
    public Uni<Order> refund(UUID orderId) {
        return orders.findOne(orderId)
                .onItem().ifNull().failWith(InvoicingProblem.NoOrder.toException(orderId))
                .flatMap(order -> order.status() == Order.Status.REFUNDED
                        ? Uni.createFrom().item(order)
                        : gateway.refund(order)
                                .replaceWith(() -> {
                                    order.refunded();
                                    return order;
                                })
                                .call(orders::save))
                .onFailure(CheckoutService::conflict).retry().atMost(CONFLICT_RETRIES);
    }

    /**
     * The session the order paid for was cancelled in time: its payment is given back, now or as soon as the payment
     * provider answers ({@link #retryActivations}). Fails only when that could not be saved. Idempotent.
     */
    public Uni<Order> sessionCancelled(UUID orderId) {
        return Uni.createFrom().deferred(() -> orders.findOne(orderId)
                        .onItem().ifNull().failWith(InvoicingProblem.NoOrder.toException(orderId))
                        .call(order -> {
                            if (order.status() == Order.Status.REFUNDED) return Uni.createFrom().voidItem();
                            order.cancelled("the session was cancelled in time");
                            return orders.save(order);
                        }))
                .onFailure(CheckoutService::conflict).retry().atMost(CONFLICT_RETRIES)
                .flatMap(order -> order.awaitsRefund() ? giveBack(order) : Uni.createFrom().item(order));
    }

    /**
     * Handles a notification of the payment provider. Notifications about unknown checkouts (e.g. of other
     * applications on the same account) are ignored.
     */
    public Uni<Void> onNotification(String payload, String signature) {
        var event = gateway.parse(payload, signature);
        if (event instanceof PaymentGateway.AccountUpdated updated) {
            return accounts.onAccountUpdated(updated.state());
        }
        if (!(event instanceof PaymentGateway.Notification notification)) {
            return Uni.createFrom().voidItem();
        }
        return orders.tenantOfSession(notification.session())
                .onItem().ifNotNull().transformToUni(tenant -> tenants.run(TenantId.of(tenant),
                        () -> settle(notification.session(), notification.outcome())))
                .replaceWithVoid();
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
                        : gateway.outcomeOf(o.checkoutSession(), o.merchantAccount())
                                .flatMap(outcome -> outcome == Outcome.OPEN ? Uni.createFrom().item(o) : settle(o.checkoutSession(), outcome))
                                .onFailure().recoverWithItem(o));
    }

    public Uni<List<Order>> ordersOf(UUID customer) {
        return orders.findByCustomer(customer);
    }

    public Uni<List<Order>> ordersIn(Order.Status status) {
        return orders.findByStatus(status);
    }

    /** Whether customers paid for the article: what they bought for good must not be removed. */
    public Uni<Boolean> sold(UUID article) {
        return orders.sold(article);
    }

    /** How many of a business's payments are listed, the latest. */
    private static final int LATEST_PAYMENTS = 200;

    /** What was paid to the business, refunded since or not, the latest payment first; at most the 200 latest. */
    public Uni<List<Order>> payments() {
        return orders.findPaid(LATEST_PAYMENTS);
    }

    /** The products waiting to be collected at the studio, oldest first. */
    public Uni<List<Order>> toCollect() {
        return orders.findToCollect();
    }

    /** The order's product was handed over at the studio: idempotent. */
    public Uni<Order> handOver(UUID id) {
        return orders.findOne(id)
                .onItem().ifNull().failWith(InvoicingProblem.NoOrder.toException(id))
                .invoke(Order::handedOver)
                .call(orders::save)
                .onFailure(CheckoutService::conflict).retry().atMost(CONFLICT_RETRIES);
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
                .onItem().ifNotNull().call(order -> order.isAppointment() && (order.status() == Order.Status.EXPIRED || order.status() == Order.Status.FAILED)
                        ? appointments.release(order.appointment(), order.customer())
                        : Uni.createFrom().voidItem())
                .onItem().ifNotNull().transformToUni(order -> order.awaitsActivation() ? activate(order) : Uni.createFrom().item(order));
    }

    /** Gives what was paid; when it never will be, or was paid already, gives the payment back. What fails is tried again later. */
    Uni<Order> activate(Order order) {
        if (order.awaitsRefund()) return giveBack(order);
        // pta-booking was away too long: a session whose day is over is not booked any more
        if (order.isAppointment() && order.startDate().isBefore(LocalDate.now())) return notGiven(order, "the session's day is over");
        return paidTwice(order).flatMap(twice -> twice ? notGiven(order, PAID_TWICE) : give(order));
    }

    private Uni<Order> give(Order order) {
        // a product: nothing to create, it waits at the studio, or in the shop's files once the order says it is theirs
        Uni<CustomerAccounts.Activation> attempt = order.isProduct() || order.isDigital()
                ? Uni.createFrom().item(new CustomerAccounts.Activation.Done())
                : order.isGift()
                ? gifts.paid(order.gift(), order.id())
                : order.isLicence()
                ? licences.grant(order.buyer(), order.article(), order.id())
                : order.isProgram()
                ? programmes.assign(order.customer(), order.program(), order.id())
                : order.isPack()
                ? programmes.open(order.customer(), order.pack(), order.id())
                : order.isAppointment()
                ? appointments.confirm(order.appointment(), order.customer(), order.id())
                : customers.purchase(order.customer(), order.article(), order.startDate(), order.id());
        return attempt
                .flatMap(activation -> orders.findOne(order.id()).call(fresh -> {
                    // given by a concurrent attempt, or to be refunded: paid twice
                    if (!fresh.awaitsActivation()) return Uni.createFrom().item(fresh);
                    if (activation instanceof CustomerAccounts.Activation.Failed failed) {
                        LOG.warnf("order %s: activation failed (%s)%s", fresh.id(), failed.error(), failed.transientFailure() ? "" : ", refunding");
                        fresh.activationFailed(failed.error(), failed.transientFailure());
                    } else {
                        fresh.activated();
                    }
                    return orders.save(fresh);
                }).onFailure(CheckoutService::conflict).retry().atMost(CONFLICT_RETRIES))
                .flatMap(o -> o.awaitsRefund() ? giveBack(o) : Uni.createFrom().item(o));
    }

    /**
     * Whether another payment already gives, for good, what the order sells. Of two received at once, the last one is to
     * be refunded: whichever order sees both says so, before either is given (a save based on what was read before is
     * refused), so that exactly one is.
     */
    private Uni<Boolean> paidTwice(Order order) {
        if (!order.isForGood()) return Uni.createFrom().item(false);
        return Uni.createFrom().deferred(() -> orders.findByCustomer(order.customer()).flatMap(all -> {
            // compared as stored, like the others: a storage may round the times
            var stored = all.stream().filter(o -> o.id().equals(order.id())).findFirst().orElse(order);
            var others = all.stream().filter(o -> o.givesAlready(stored)).toList();
            if (others.stream().anyMatch(o -> o.status() == Order.Status.ACTIVATED || o.paidBefore(stored))) return Uni.createFrom().item(true);
            return Multi.createFrom().iterable(others)
                    .onItem().transformToUniAndConcatenate(o -> {
                        o.toRefund(PAID_TWICE);
                        return orders.save(o);
                    })
                    .collect().asList().replaceWith(false);
        })).onFailure(CheckoutService::conflict).retry().atMost(CONFLICT_RETRIES);
    }

    /** The order will not be given: its payment is given back, whatever it takes. */
    private Uni<Order> notGiven(Order order, String reason) {
        return Uni.createFrom().deferred(() -> orders.findOne(order.id()).call(o -> {
            if (!o.awaitsActivation()) return Uni.createFrom().voidItem();
            LOG.warnf("order %s: %s, refunding", o.id(), reason);
            o.toRefund(reason);
            return orders.save(o);
        })).onFailure(CheckoutService::conflict).retry().atMost(CONFLICT_RETRIES)
                .flatMap(o -> o.awaitsRefund() ? giveBack(o) : Uni.createFrom().item(o));
    }

    /** Gives back the payment of an order that waits for it; when the provider fails, it is tried again later. */
    private Uni<Order> giveBack(Order order) {
        return refund(order.id()).onFailure().recoverWithUni(f -> {
            LOG.errorf("order %s: refund failed: %s", order.id(), f.getMessage());
            return Uni.createFrom().deferred(() -> orders.findOne(order.id()).call(o -> {
                if (!o.awaitsRefund()) return Uni.createFrom().voidItem();
                o.refundFailed();
                return orders.save(o);
            })).onFailure(CheckoutService::conflict).retry().atMost(CONFLICT_RETRIES);
        });
    }

    /** Tries again the paid orders still to be given, or refunded, in each business having some. */
    @Scheduled(every = "${pta.activation.retry-every}", concurrentExecution = Scheduled.ConcurrentExecution.SKIP)
    public Uni<Void> retryActivations() {
        return orders.tenantsAwaitingActivation()
                .onItem().transformToMulti(list -> Multi.createFrom().iterable(list))
                .onItem().transformToUniAndConcatenate(tenant -> tenants.run(TenantId.of(tenant), this::retryActivationsHere))
                .collect().asList()
                .replaceWithVoid();
    }

    /** {@link #retryActivations()} in the current business. */
    Uni<Void> retryActivationsHere() {
        return ordersIn(Order.Status.PAID)
                .onItem().transformToMulti(list -> Multi.createFrom().iterable(list))
                .filter(order -> order.activationDue(Instant.now()))
                .onItem().transformToUniAndConcatenate(this::activate)
                .collect().asList()
                .replaceWithVoid();
    }

    private static boolean conflict(Throwable f) {
        return is(f, InvoicingProblem.ConcurrentModification);
    }

    private static boolean is(Throwable f, InvoicingProblem problem) {
        return f instanceof ch.obya.pta.common.domain.util.Problem.Exception p && problem.name().equals(p.code());
    }
}
