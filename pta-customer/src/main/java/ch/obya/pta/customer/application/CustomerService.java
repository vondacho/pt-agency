package ch.obya.pta.customer.application;

import ch.obya.pta.common.application.EventPublisher;
import ch.obya.pta.common.domain.util.CommonProblem;
import ch.obya.pta.common.domain.util.EntityFinder;
import ch.obya.pta.customer.domain.aggregate.Customer;
import ch.obya.pta.customer.domain.aggregate.Gift;
import ch.obya.pta.customer.domain.event.CustomerRemoved;
import ch.obya.pta.customer.domain.repository.CustomerRepository;
import ch.obya.pta.customer.domain.util.CustomerProblem;
import ch.obya.pta.customer.domain.vo.*;
import io.smallrye.mutiny.Uni;
import jakarta.annotation.Nullable;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

import ch.obya.pta.customer.domain.entity.Subscription;
import ch.obya.pta.customer.domain.entity.SubscriptionRequest;
import ch.obya.pta.customer.domain.vo.ArticleId;
import ch.obya.pta.customer.domain.vo.SubscriptionRequestId;
import ch.obya.pta.common.domain.vo.Validity;
import java.time.LocalDate;
import static ch.obya.pta.common.util.search.AttributeFilter.equal;
import static ch.obya.pta.common.util.search.AttributeFilter.notEqual;

@ApplicationScoped
public class CustomerService {

    @Inject
    CustomerRepository repository;
    @Inject
    EventPublisher eventPublisher;

    public Uni<CustomerId> create(Person person,
                                  PhysicalAddress deliveryAddress,
                                  PhysicalAddress billingAddress,
                                  EmailAddress emailAddress,
                                  PhoneNumber phoneNumber,
                                  String notes) {

        return checkUniqueness(null, person, emailAddress).replaceWith(
                Uni.createFrom().item(
                                new Customer(
                                        person,
                                        deliveryAddress,
                                        billingAddress,
                                        emailAddress,
                                        phoneNumber,
                                        notes
                                ))
                        .flatMap(c -> repository.save(c).replaceWith(c))
                        .flatMap(c -> eventPublisher.publish(c.domainEvents()).replaceWith(c))
                        .map(Customer::id)
        );
    }

    public Uni<Void> modify(CustomerId customerId, Consumer<Customer.Modifier> patches) {
        return findOne(customerId)
                .map(c -> {
                    var modifier = c.modify();
                    patches.accept(modifier);
                    modifier.done();
                    return c;
                })
                .flatMap(c -> {
                    var state = c.state();
                    return checkUniqueness(customerId, state.person(), state.emailAddress()).replaceWith(c);
                })
                .flatMap(c -> repository.save(c).replaceWith(c))
                .flatMap(c -> eventPublisher.publish(c.domainEvents()));
    }

    private Uni<Void> checkUniqueness(@Nullable CustomerId exclude, Person person, EmailAddress emailAddress) {
        return repository.findByCriteria(exclude != null ?
                Map.of(
                        "id", List.of(notEqual(exclude)),
                        "firstName", List.of(equal(person.firstName())),
                        "lastName", List.of(equal(person.lastName())),
                        "birth", List.of(equal(person.birth())),
                        "email", List.of(equal(emailAddress))
                ): Map.of(
                        "firstName", List.of(equal(person.firstName())),
                        "lastName", List.of(equal(person.lastName())),
                        "birth", List.of(equal(person.birth())),
                        "email", List.of(equal(emailAddress))
                ))
                .flatMap(l -> l.isEmpty() ?
                        Uni.createFrom().voidItem() :
                        Uni.createFrom().failure(CustomerProblem.AlreadyExisting
                                .toException(person.firstName(), person.lastName(), person.birth(), emailAddress).get()));
    }

    public Uni<Void> remove(CustomerId customerId, Boolean force) {
        return findOne(customerId)
                .flatMap(c -> (force ? repository.remove(customerId) : repository.save(c.close())).replaceWith(c))
                .flatMap(c -> eventPublisher.publish(force ? Set.of(new CustomerRemoved(customerId)) : c.domainEvents()));
    }

    public Uni<Customer> findOne(CustomerId id) {
        return EntityFinder.find(Customer.class, id, repository::findOne, CommonProblem.EntityNotFound);
    }

    @Inject
    ArticleCatalogue catalogue;

    /** A customer requests a subscription article, to be confirmed by the agency. */
    public Uni<SubscriptionRequest> requestSubscription(CustomerId customerId, ArticleId article) {
        return catalogue.termsOf(article) // the article must exist
                .flatMap(terms -> findOne(customerId).invoke(c -> {
                    if (terms.trial() && !c.newcomer(article)) {
                        throw CustomerProblem.TrialForNewcomers.toException(terms.name()).get();
                    }
                }))
                .flatMap(c -> {
                    var request = c.request(article);
                    return repository.save(c).replaceWith(request);
                });
    }

    public Uni<SubscriptionRequest> cancelSubscriptionRequest(CustomerId customerId, SubscriptionRequestId request) {
        return findOne(customerId)
                .flatMap(c -> {
                    var cancelled = c.cancelRequest(request);
                    return repository.save(c).replaceWith(cancelled);
                });
    }

    /**
     * The agency confirms a request (paid at the desk): the subscription starts on {@code from} (default today)
     * for the article's duration, with the sessions the article includes.
     */
    public Uni<SubscriptionRequest> confirmSubscriptionRequest(CustomerId customerId, SubscriptionRequestId request, LocalDate from) {
        return findOne(customerId)
                .flatMap(c -> {
                    var article = c.requestAt(request).articleId();
                    return subscriptionTo(article, from)
                            .map(subscription -> c.confirm(request, subscription))
                            .flatMap(confirmed -> repository.save(c).replaceWith(confirmed));
                });
    }

    /**
     * Records a subscription bought online (payment reference {@code payment}, pta-invoicing's order), starting on
     * {@code from} (default today). Idempotent for a payment.
     */
    public Uni<SubscriptionRequest> purchase(CustomerId customerId, ArticleId article, LocalDate from, String payment) {
        return findOne(customerId)
                .flatMap(c -> subscriptionTo(article, from)
                        .map(subscription -> c.purchase(subscription, payment))
                        .flatMap(purchased -> repository.save(c).replaceWith(purchased)));
    }

    /**
     * The customer has what they were offered, from today or from the day after the one they hold for the same article.
     * Idempotent for a gift.
     */
    public Uni<SubscriptionRequest> receive(CustomerId customerId, Gift gift) {
        return findOne(customerId).flatMap(c -> {
            var received = c.receive(gift.item(), LocalDate.now(), "gift:" + gift.id());
            return repository.save(c).replaceWith(received);
        });
    }

    /** The customer has the months or sessions they earned. Idempotent for the id. */
    public Uni<Subscription> reward(CustomerId customerId, SubscriptionId id, Gift.Item item) {
        return findOne(customerId).flatMap(c -> {
            var earned = c.reward(id, item, LocalDate.now());
            return repository.save(c).replaceWith(earned);
        });
    }

    /** The business gives the customer a free pass for one session of the article, valid one month from today. */
    public Uni<Subscription> offerSession(CustomerId customerId, ArticleId session) {
        return offerSession(customerId, session, SubscriptionId.create(), false);
    }

    /**
     * The same, idempotent for the pass's id.
     *
     * @param reward earned by bringing a new client
     */
    public Uni<Subscription> offerSession(CustomerId customerId, ArticleId session, SubscriptionId id, boolean reward) {
        return catalogue.termsOf(session)
                .invoke(terms -> {
                    if (!terms.session()) throw CustomerProblem.NotASession.toException(terms.name()).get();
                })
                .flatMap(terms -> findOne(customerId))
                .flatMap(c -> {
                    var pass = c.offer(id, session, LocalDate.now(), reward);
                    return repository.save(c).replaceWith(pass);
                });
    }

    /**
     * Whether the customer can buy the article from {@code from}, checked before taking a payment: not when it would
     * overlap a subscription they hold ({@code heldUntil} its last day), nor a trial for who is no newcomer.
     */
    public Uni<PurchaseCheck> checkPurchase(CustomerId customerId, ArticleId article, LocalDate from) {
        var start = from != null ? from : LocalDate.now();
        return catalogue.termsOf(article).flatMap(terms -> findOne(customerId).map(c -> {
            if (terms.trial() && !c.newcomer(article)) return new PurchaseCheck(false, null, PurchaseCheck.TRIAL_TAKEN);
            var candidate = new Subscription(new Validity(start, start.plus(terms.duration()).minusDays(1)),
                    terms.quota(), terms.credits(), article);
            return c.overlapping(candidate)
                    .map(s -> new PurchaseCheck(false, s.state().validity().to(), PurchaseCheck.OVERLAP))
                    .orElseGet(() -> new PurchaseCheck(true, null, null));
        }));
    }

    /** @param reason {@value #OVERLAP} or {@value #TRIAL_TAKEN} when not possible */
    public record PurchaseCheck(boolean possible, LocalDate heldUntil, String reason) {
        public static final String OVERLAP = "OVERLAP";
        public static final String TRIAL_TAKEN = "TRIAL_TAKEN";
    }

    /** Whether the customer has never been a customer of the business (may take its trial). */
    public Uni<Boolean> newcomer(CustomerId customerId) {
        return findOne(customerId).map(c -> c.newcomer());
    }

    /**
     * The subscription of the customer that buying the article from {@code from} would overlap, if any: checked
     * before taking a payment.
     */
    public Uni<java.util.Optional<Subscription>> overlappedBy(CustomerId customerId, ArticleId article, LocalDate from) {
        return findOne(customerId).flatMap(c -> subscriptionTo(article, from).map(c::overlapping));
    }

    /** Pays for a booked session with the subscription; refused (SubscriptionWithoutCredit) when none is left. */
    public Uni<Subscription> chargeFor(CustomerId customerId, SubscriptionId subscription, String session) {
        return findOne(customerId)
                .flatMap(c -> {
                    var charged = c.chargeFor(subscription, session);
                    return repository.save(c).replaceWith(charged);
                });
    }

    /** Gives the subscription back what a cancelled session cost. */
    public Uni<Subscription> refundFor(CustomerId customerId, SubscriptionId subscription, String session) {
        return findOne(customerId)
                .flatMap(c -> {
                    var refunded = c.refundFor(subscription, session);
                    return repository.save(c).replaceWith(refunded);
                });
    }

    /** A subscription to the article from {@code from} (default today), on the article's terms. */
    private Uni<Subscription> subscriptionTo(ArticleId article, LocalDate from) {
        var start = from != null ? from : LocalDate.now();
        return catalogue.termsOf(article).map(terms -> new Subscription(
                new Validity(start, start.plus(terms.duration()).minusDays(1)),
                terms.quota(), terms.credits(), article));
    }
}