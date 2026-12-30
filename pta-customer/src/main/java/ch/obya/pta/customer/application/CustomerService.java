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
import java.util.function.Function;

import ch.obya.pta.customer.domain.entity.Subscription;
import ch.obya.pta.customer.domain.entity.SubscriptionRequest;
import ch.obya.pta.customer.domain.vo.ArticleId;
import ch.obya.pta.customer.domain.vo.SubscriptionRequestId;
import ch.obya.pta.common.domain.vo.Validity;
import java.time.Instant;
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
        Function<Customer, Customer> modified = c -> {
            var modifier = c.modify();
            patches.accept(modifier);
            modifier.done();
            return c;
        };
        return findOne(customerId)
                .map(modified)
                .flatMap(c -> checkUniqueness(customerId, c.state().person(), c.state().emailAddress()))
                .flatMap(x -> repository.change(customerId, modified))
                .flatMap(c -> eventPublisher.publish(c.domainEvents()));
    }

    /** The language the client uses on the business's site; nothing is written when it is known already. */
    public Uni<Void> speaks(CustomerId id, String language) {
        return findOne(id).flatMap(known -> language != null && language.equals(known.state().language()) ? Uni.createFrom().voidItem()
                : repository.change(id, c -> {
                    c.modify().speak(language).done();
                    return c;
                }).flatMap(c -> eventPublisher.publish(c.domainEvents())));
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
                .flatMap(c -> (force ? repository.remove(customerId) : repository.change(customerId, found -> found.close(Closure.By.OWNER, Instant.now()))).replaceWith(c))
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
                .flatMap(terms -> repository.change(customerId, c -> {
                    if (terms.trial() && !c.newcomer(article)) {
                        throw CustomerProblem.TrialForNewcomers.toException(terms.name()).get();
                    }
                    return c.request(article);
                }));
    }

    public Uni<SubscriptionRequest> cancelSubscriptionRequest(CustomerId customerId, SubscriptionRequestId request) {
        return repository.change(customerId, c -> c.cancelRequest(request));
    }

    /**
     * The agency confirms a request (paid at the desk): the subscription starts on {@code from} (default today)
     * for the article's duration, with the sessions the article includes.
     */
    public Uni<SubscriptionRequest> confirmSubscriptionRequest(CustomerId customerId, SubscriptionRequestId request, LocalDate from) {
        return findOne(customerId)
                .flatMap(c -> subscriptionTo(c.requestAt(request).articleId(), from))
                .flatMap(subscription -> repository.change(customerId, c -> c.confirm(request, subscription)));
    }

    /**
     * Records a subscription bought online (payment reference {@code payment}, pta-invoicing's order), starting on
     * {@code from} (default today). Idempotent for a payment.
     */
    public Uni<SubscriptionRequest> purchase(CustomerId customerId, ArticleId article, LocalDate from, String payment) {
        return findOne(customerId)
                .flatMap(c -> subscriptionTo(article, from))
                .flatMap(subscription -> repository.change(customerId, c -> c.purchase(subscription, payment)));
    }

    /**
     * The customer has what they were offered, from today or from the day after the one they hold for the same article.
     * Idempotent for a gift.
     */
    public Uni<SubscriptionRequest> receive(CustomerId customerId, Gift gift) {
        return repository.change(customerId, c -> c.receive(gift.item(), LocalDate.now(), "gift:" + gift.id()));
    }

    /** The customer has the months or sessions they earned. Idempotent for the id. */
    public Uni<Subscription> reward(CustomerId customerId, SubscriptionId id, Gift.Item item) {
        return repository.change(customerId, c -> c.reward(id, item, LocalDate.now()));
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
                .flatMap(terms -> repository.change(customerId, c -> c.offer(id, session, LocalDate.now(), reward)));
    }

    /**
     * Whether the customer can buy the article from {@code from}, checked before taking a payment: not when it would
     * overlap a subscription they hold ({@code heldUntil} its last day), nor a trial for who is no newcomer, nor when
     * their account is closed.
     */
    public Uni<PurchaseCheck> checkPurchase(CustomerId customerId, ArticleId article, LocalDate from) {
        var start = from != null ? from : LocalDate.now();
        return catalogue.termsOf(article).flatMap(terms -> findOne(customerId).map(c -> {
            if (c.closed()) return new PurchaseCheck(false, null, PurchaseCheck.ACCOUNT_CLOSED);
            if (terms.trial() && !c.newcomer(article)) return new PurchaseCheck(false, null, PurchaseCheck.TRIAL_TAKEN);
            var candidate = new Subscription(new Validity(start, start.plus(terms.duration()).minusDays(1)),
                    terms.quota(), terms.credits(), article);
            return c.overlapping(candidate)
                    .map(s -> new PurchaseCheck(false, s.state().validity().to(), PurchaseCheck.OVERLAP))
                    .orElseGet(() -> new PurchaseCheck(true, null, null));
        }));
    }

    /** @param reason {@value #OVERLAP}, {@value #TRIAL_TAKEN} or {@value #ACCOUNT_CLOSED} when not possible */
    public record PurchaseCheck(boolean possible, LocalDate heldUntil, String reason) {
        public static final String OVERLAP = "OVERLAP";
        public static final String TRIAL_TAKEN = "TRIAL_TAKEN";
        public static final String ACCOUNT_CLOSED = "ACCOUNT_CLOSED";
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
        return repository.change(customerId, c -> c.chargeFor(subscription, session));
    }

    /** The same, as told by an event of {@code when}; nothing when a later one about the session was heard. */
    public Uni<Subscription> chargeFor(CustomerId customerId, SubscriptionId subscription, String session, Instant when) {
        return repository.change(customerId, c -> c.chargeFor(subscription, session, when));
    }

    /** Gives the subscription back what a cancelled session cost. */
    public Uni<Subscription> refundFor(CustomerId customerId, SubscriptionId subscription, String session) {
        return repository.change(customerId, c -> c.refundFor(subscription, session));
    }

    /**
     * The same, as told by an event of {@code when}; nothing when a later one about the session was heard.
     *
     * @param byBusiness the business cancelled the session: a pass can then still be used for {@link Subscription#GRACE}
     */
    public Uni<Subscription> refundFor(CustomerId customerId, SubscriptionId subscription, String session, Instant when, boolean byBusiness) {
        var usableUntil = byBusiness ? LocalDate.now().plus(Subscription.GRACE) : null;
        return repository.change(customerId, c -> c.refundFor(subscription, session, when, usableUntil));
    }

    /** A subscription to the article from {@code from} (default today), on the article's terms. */
    private Uni<Subscription> subscriptionTo(ArticleId article, LocalDate from) {
        var start = from != null ? from : LocalDate.now();
        return catalogue.termsOf(article).map(terms -> new Subscription(
                new Validity(start, start.plus(terms.duration()).minusDays(1)),
                terms.quota(), terms.credits(), article));
    }
}