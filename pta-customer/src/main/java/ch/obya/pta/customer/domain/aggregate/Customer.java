package ch.obya.pta.customer.domain.aggregate;

import ch.obya.pta.common.domain.entity.BaseEntity;
import ch.obya.pta.common.domain.util.CommonProblem;
import ch.obya.pta.common.domain.vo.Name;
import ch.obya.pta.common.util.validation.Checker;
import ch.obya.pta.customer.domain.util.CustomerProblem;
import ch.obya.pta.customer.domain.entity.Subscription;
import ch.obya.pta.customer.domain.entity.SubscriptionRequest;
import ch.obya.pta.customer.domain.event.CustomerCreated;
import ch.obya.pta.customer.domain.event.CustomerModified;
import ch.obya.pta.customer.domain.util.PhoneNumberChecker;
import ch.obya.pta.customer.domain.vo.*;
import lombok.AccessLevel;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static ch.obya.pta.common.domain.util.CommonProblem.ifNullThrow;
import static ch.obya.pta.common.domain.util.CommonProblem.ifThrow;

public class Customer extends BaseEntity<Customer, CustomerId, Customer.State> {

    private final Set<Subscription> subscriptions = new HashSet<>();
    private final List<SubscriptionRequest> requests = new ArrayList<>();
    private Closure closure;

    @lombok.Builder(builderClassName = "Builder", toBuilder = true, access = AccessLevel.PRIVATE)
    public record State(
        Person person,
        PhysicalAddress deliveryAddress,
        PhysicalAddress billingAddress,
        EmailAddress emailAddress,
        PhoneNumber phoneNumber,
        String notes,
        /* the one they last used on the business's site, for its e-mails; null until known */
        String language) {

        /** Of who was forgotten: nobody's. */
        private static final State NOBODY = new State(null, null, null, null, null, null, null);
    }

    public Customer(CustomerId id, Person person, PhysicalAddress deliveryAddress, PhysicalAddress billingAddress, EmailAddress emailAddress, PhoneNumber phoneNumber, String notes) {
        super(id, new State(person, deliveryAddress, billingAddress, emailAddress, phoneNumber, notes, null));
        ifNullThrow(person, CommonProblem.AttributeNotNull.toException("Customer.person"));
        state = validate(state);
        andEvent(new CustomerCreated(id));
    }

    public Customer(Person person, PhysicalAddress deliveryAddress, PhysicalAddress billingAddress, EmailAddress emailAddress, PhoneNumber phoneNumber, String notes) {
        this(CustomerId.create(), person, deliveryAddress, billingAddress, emailAddress, phoneNumber, notes);
    }

    private Customer(CustomerId id) {
        super(id, State.NOBODY);
    }

    /** Who was forgotten, as stored: for rehydration only. */
    public static Customer forgotten(CustomerId id) {
        return new Customer(id);
    }

    public Set<Subscription> subscriptions() {
        return Set.copyOf(subscriptions);
    }

    public Set<Subscription> subscriptionsAt(LocalDate at) {
        return subscriptions.stream()
                .filter(s -> at == null || s.state().validity().includes(at))
                .collect(Collectors.toSet());
    }

    @Override
    protected State cloneState() {
        return state.toBuilder().build();
    }

    /** Null when their account was never closed. */
    public Closure closure() {
        return closure;
    }

    public boolean closed() {
        return closure != null && closure.closed();
    }

    /**
     * Closes the account: what they asked for and did not pay is not waited for any more; their subscriptions stay, of no
     * use until it is opened again. Closed already: nothing changes.
     */
    public Customer close(Closure.By by, java.time.Instant now) {
        if (closed()) return this;
        closure = Closure.of(by, now);
        requests.replaceAll(r -> r.isPending() ? r.cancelled() : r);
        andEvent(new CustomerModified(id));
        return this;
    }

    /** Opens it again; what the owner closed, only the owner does. Open already: nothing changes. */
    public Customer reopen(Closure.By by, java.time.Instant now) {
        if (!closed()) return this;
        ifThrow(this::erased, CustomerProblem.AccountErased.toException());
        ifThrow(() -> closure.by() == Closure.By.OWNER && by != Closure.By.OWNER, CustomerProblem.ClosedByBusiness.toException());
        closure = closure.reopened(now);
        andEvent(new CustomerModified(id));
        return this;
    }

    /** Whether who they were is erased: what they bought is nobody's any more. */
    public boolean erased() {
        return state.person == null;
    }

    /** First and last name; null once erased. */
    public String fullName() {
        return erased() ? null : state.person.fullName();
    }

    /**
     * Erases who they were, for good, their account being closed; what they bought stays. Open again, or erased already:
     * nothing changes.
     */
    public Customer erase(java.time.Instant now) {
        if (!closed() || erased()) return this;
        state = State.NOBODY;
        closure = closure.erased(now);
        return this;
    }

    /**
     * The same, sooner than {@code pta.closure.kept}, as they asked. Not before the closing is settled: who they were is needed
     * to tell them what it cancelled.
     */
    public Customer eraseAtOnce(java.time.Instant now) {
        if (erased()) return this;
        ifThrow(() -> !closed(), CustomerProblem.AccountNotClosed.toException());
        ifThrow(() -> !closure.settled(), CustomerProblem.ClosingUnderWay.toException());
        return erase(now);
    }

    /** Takes note of what became of the closing of {@code at}; nothing when the account was closed again since. */
    public Customer settling(java.time.Instant at, java.util.function.UnaryOperator<Closure> change) {
        if (closure != null && closure.at().equals(at)) closure = change.apply(closure);
        return this;
    }

    /** A closed account takes nothing new. */
    public Customer open() {
        ifThrow(this::closed, CustomerProblem.AccountClosed.toException());
        return this;
    }

    /** Restores the closing as stored, for rehydration only. */
    public void restore(Closure closure) {
        this.closure = closure;
    }

    @Override
    protected State validate(State state) {
        return state.toBuilder()
                .person(state.person.toBuilder()
                        .firstName(state.person.firstName().standardize())
                        .lastName(state.person.lastName().standardize())
                        .build()
                )
                .deliveryAddress(physicalAddressChecker.check(state.deliveryAddress))
                .billingAddress(physicalAddressChecker.check(state.billingAddress))
                .emailAddress(emailAddressChecker.check(state.emailAddress))
                .phoneNumber(phoneNumberChecker.check(state.phoneNumber))
                .build();
    }

    public void validateWith(Checker<PhysicalAddress> checker) {
        state = state.toBuilder()
                .deliveryAddress(checker.check(state.deliveryAddress))
                .billingAddress(checker.check(state.billingAddress))
                .build();
    }

    public void add(Subscription other) {
        this.subscriptions.stream()
                .filter(s -> s.overlappedBy(other))
                .findFirst()
                .ifPresent(overlapped -> {
                    throw CustomerProblem.SubscriptionOverlapsExisting.toException(other.id(), overlapped.id()).get();
                });
        this.subscriptions.add(other);
    }

    /**
     * Gives the customer a free pass for one session of the article, valid one month from {@code from}; refused while
     * they still hold an unused one for it. Idempotent for its id.
     *
     * @param reward earned by bringing a new client
     */
    public Subscription offer(SubscriptionId id, ArticleId session, LocalDate from, boolean reward) {
        var already = held(id);
        if (already.isPresent()) return already.get();
        open();
        ifThrow(() -> subscriptions.stream().anyMatch(s -> s.offered() && s.articleId().equals(session)
                        && s.state().credits() > 0 && s.state().validity().includes(from)),
                CustomerProblem.FreePassAlreadyHeld.toException());
        var pass = Subscription.freePass(id, session, from, reward);
        add(pass);
        return pass;
    }

    /**
     * Gives the customer what they earned: sessions from {@code day}, beside what they hold; months from {@code day}, or
     * from the day after what they hold for the same article. Idempotent for its id.
     */
    public Subscription reward(SubscriptionId id, Gift.Item item, LocalDate day) {
        var already = held(id);
        if (already.isPresent()) return already.get();
        open();
        var earned = item.reward(id, day);
        for (var held = overlapping(earned); held.isPresent() && held.get().state().validity().to() != null; held = overlapping(earned)) {
            earned = item.reward(id, held.get().state().validity().to().plusDays(1));
        }
        add(earned);
        return earned;
    }

    private java.util.Optional<Subscription> held(SubscriptionId id) {
        return subscriptions.stream().filter(s -> s.id().equals(id)).findFirst();
    }

    public List<SubscriptionRequest> requests() {
        return List.copyOf(requests);
    }

    /**
     * Requests a subscription to the article; one pending request per article at most.
     */
    public SubscriptionRequest request(ArticleId articleId) {
        open();
        requests.stream()
                .filter(r -> r.isPending() && r.articleId().equals(articleId))
                .findFirst()
                .ifPresent(r -> {
                    throw CustomerProblem.RequestAlreadyPending.toException(articleId.id()).get();
                });
        var request = SubscriptionRequest.pending(articleId);
        requests.add(request);
        return request;
    }

    /** Cancels a pending request. */
    public SubscriptionRequest cancelRequest(SubscriptionRequestId id) {
        var request = pendingRequest(id);
        return replace(request, request.cancelled());
    }

    /**
     * Confirms a pending request with the subscription the agency sold: it must be for the requested article,
     * and it must not overlap an existing subscription to the same article.
     */
    public SubscriptionRequest confirm(SubscriptionRequestId id, Subscription subscription) {
        open();
        var request = pendingRequest(id);
        ifThrow(() -> !request.articleId().equals(subscription.articleId()),
                CustomerProblem.RequestOfOtherArticle.toException(id.id(), request.articleId().id(), subscription.articleId().id()));
        add(subscription);
        return replace(request, request.confirmed(subscription.id()));
    }

    /** What they were offered, from {@code day}, or from the day after the one held for the same article. */
    public SubscriptionRequest receive(Gift.Item item, LocalDate day, String reference) {
        var subscription = item.from(day);
        for (var held = overlapping(subscription); held.isPresent() && held.get().state().validity().to() != null; held = overlapping(subscription)) {
            subscription = item.from(held.get().state().validity().to().plusDays(1));
        }
        return purchase(subscription, reference);
    }

    /**
     * Records a subscription bought online with the given payment: the customer's pending request for the article,
     * if any, is confirmed with it; otherwise a confirmed request is added. Buying again with the same payment
     * changes nothing (payment notifications may come more than once). Recorded even if the account was closed while they
     * paid: they find it when they come back.
     */
    public SubscriptionRequest purchase(Subscription subscription, String payment) {
        ifNullThrow(payment, CommonProblem.AttributeNotNull.toException("payment"));
        var already = requests.stream().filter(r -> payment.equals(r.payment())).findFirst();
        if (already.isPresent()) {
            return already.get();
        }
        add(subscription);
        var pending = requests.stream()
                .filter(r -> r.isPending() && r.articleId().equals(subscription.articleId()))
                .findFirst();
        if (pending.isPresent()) {
            return replace(pending.get(), pending.get().paid(subscription.id(), payment));
        }
        var purchased = SubscriptionRequest.purchased(subscription.articleId(), subscription.id(), payment);
        requests.add(purchased);
        return purchased;
    }

    /**
     * Whether the customer may take a trial ({@code trial}, an article to try the business): never a customer of it, i.e.
     * no subscription ever, whatever its state (neither a free pass nor a reward counts), and no request waiting for another article.
     */
    public boolean newcomer(ArticleId trial) {
        return subscriptions.stream().allMatch(s -> s.offered() || s.reward()) && requests.stream().noneMatch(r -> r.isPending() && !r.articleId().equals(trial));
    }

    /** {@link #newcomer(ArticleId)} for no article in particular. */
    public boolean newcomer() {
        return newcomer(null);
    }

    /** The subscription held for the same article that the candidate would overlap, if any: of several, the one ending last. */
    public java.util.Optional<Subscription> overlapping(Subscription candidate) {
        return subscriptions.stream().filter(s -> s.overlappedBy(candidate)).max(java.util.Comparator.comparing(
                s -> s.state().validity().to(), java.util.Comparator.nullsLast(java.util.Comparator.naturalOrder())));
    }

    public SubscriptionRequest requestAt(SubscriptionRequestId id) {
        return requests.stream()
                .filter(r -> r.id().equals(id))
                .findFirst()
                .orElseThrow(CommonProblem.EntityNotFound.toException("SubscriptionRequest", id.id()));
    }

    /**
     * Restores a subscription as stored, for rehydration only: two of the same article may overlap by now, a session
     * having come back to one used up, or one lasting longer for a session the business cancelled.
     */
    public void restore(Subscription subscription) {
        subscriptions.add(subscription);
    }

    /** Restores a request as stored, for rehydration only. */
    public void restore(SubscriptionRequest request) {
        requests.add(request);
    }

    private SubscriptionRequest pendingRequest(SubscriptionRequestId id) {
        var request = requestAt(id);
        ifThrow(() -> !request.isPending(), CustomerProblem.RequestNotPending.toException(id.id(), request.status()));
        return request;
    }

    private SubscriptionRequest replace(SubscriptionRequest current, SubscriptionRequest next) {
        requests.set(requests.indexOf(current), next);
        return next;
    }

    /** Pays for the session with the subscription (one credit of a limited one; refused when none is left). */
    public Subscription chargeFor(SubscriptionId subscription, String session) {
        var s = subscriptionAt(subscription);
        s.chargeFor(session);
        return s;
    }

    /** Gives the subscription back what the session cost. */
    public Subscription refundFor(SubscriptionId subscription, String session) {
        var s = subscriptionAt(subscription);
        s.refundFor(session);
        return s;
    }

    /** The same, as told by an event of {@code when} (see {@link Subscription#chargeFor(String, java.time.Instant)}). */
    public Subscription chargeFor(SubscriptionId subscription, String session, java.time.Instant when) {
        var s = subscriptionAt(subscription);
        s.chargeFor(session, when);
        return s;
    }

    /** The same, as told by an event of {@code when} (see {@link Subscription#refundFor(String, java.time.Instant, LocalDate)}). */
    public Subscription refundFor(SubscriptionId subscription, String session, java.time.Instant when, LocalDate usableUntil) {
        var s = subscriptionAt(subscription);
        s.refundFor(session, when, usableUntil);
        return s;
    }

    public Subscription subscriptionAt(SubscriptionId subscriptionId) {
        return subscriptions.stream()
                .filter(s -> s.id().equals(subscriptionId))
                .findFirst()
                .orElseThrow(CommonProblem.EntityNotFound.toException("Subscription", subscriptionId));
    }

    /** Refused once who they were is erased. */
    public Customer.Modifier modify() {
        ifThrow(this::erased, CustomerProblem.AccountErased.toException());
        return this.new Modifier();
    }

    public class Modifier {
        private final State.Builder stateBuilder = state.toBuilder();
        private final Person.Builder personBuilder = state.person.toBuilder();

        public Modifier rename(Name firstName, Name lastName) {
            if (firstName != null) personBuilder.firstName(firstName.standardize());
            if (lastName != null) personBuilder.lastName(lastName.standardize());
            return this;
        }

        public Modifier redefine(Person.Birth birth, Person.Gender gender) {
            if (birth != null) personBuilder.birth(birth);
            if (gender != null) personBuilder.gender(gender);
            return this;
        }

        public Modifier relocate(PhysicalAddress delivery, PhysicalAddress billing) {
            if (delivery != null) stateBuilder.deliveryAddress(delivery);
            if (billing != null) stateBuilder.billingAddress(billing);
            return this;
        }

        public Modifier reconnect(EmailAddress email, PhoneNumber phone) {
            if (email != null) stateBuilder.emailAddress(emailAddressChecker.check(email));
            if (phone != null) stateBuilder.phoneNumber(phoneNumberChecker.check(phone));
            return this;
        }

        /** One of the languages the platform speaks. */
        public Modifier speak(String language) {
            ifThrow(() -> language == null || !LANGUAGES.contains(language), CustomerProblem.LanguageUnknown.toException(language));
            stateBuilder.language(language);
            return this;
        }

        public Modifier annotate(String notes) {
            stateBuilder.notes(notes);
            return this;
        }

        public void done() {
            state = stateBuilder.person(personBuilder.build()).build();
            andEvent(new CustomerModified(id));
        }
    }

    /** Those of the sites and of the e-mails. */
    public static final Set<String> LANGUAGES = Set.of("fr", "en", "es", "pt", "de");

    private static final Checker<EmailAddress> emailAddressChecker = new EmailAddress.EmailAddressChecker();
    private static final Checker<PhoneNumber> phoneNumberChecker = new PhoneNumberChecker();
    private static final Checker<PhysicalAddress> physicalAddressChecker = input -> input;
}
