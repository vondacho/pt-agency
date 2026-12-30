package ch.obya.pta.customer.application;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.Period;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.List;
import java.util.function.UnaryOperator;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.jboss.logging.Logger;

import io.smallrye.mutiny.Multi;
import io.smallrye.mutiny.Uni;

import ch.obya.pta.common.domain.util.Problem;
import ch.obya.pta.common.tenant.TenantContext;
import ch.obya.pta.common.tenant.TenantId;
import ch.obya.pta.common.tenant.Tenants;
import ch.obya.pta.customer.domain.aggregate.Customer;
import ch.obya.pta.customer.domain.aggregate.News;
import ch.obya.pta.customer.domain.entity.Subscription;
import ch.obya.pta.customer.domain.repository.CustomerRepository;
import ch.obya.pta.customer.domain.util.CustomerProblem;
import ch.obya.pta.customer.domain.vo.ArticleId;
import ch.obya.pta.customer.domain.vo.Closure;
import ch.obya.pta.customer.domain.vo.CustomerId;

/**
 * Closes a client's account, and opens it again. The account is closed at once; their bookings to come are cancelled by
 * pta-booking and their health answers erased by pta-training, asked at once and each minute until they answered. Then
 * the client is told by e-mail.
 */
@ApplicationScoped
public class ClosureService {

    private static final Logger LOG = Logger.getLogger(ClosureService.class);

    @Inject
    CustomerRepository customers;
    @Inject
    CustomerService customerService;
    @Inject
    InvitationService invitations;
    @Inject
    ClientBookings bookings;
    @Inject
    HealthAnswers answers;
    @Inject
    ArticleCatalogue catalogue;
    @Inject
    BusinessDirectory directory;
    @Inject
    ClosureMail mail;
    @Inject
    Tenants tenants;
    @Inject
    TenantContext tenant;

    /** How long who closes the account, or thinks of it, waits for the others. */
    private static final Duration PATIENCE = Duration.ofSeconds(4);

    /** How long their name and contact details are kept once the account is closed. */
    @ConfigProperty(name = "pta.closure.kept")
    Period kept;

    /**
     * What closing the account costs, or cost, the client.
     *
     * @param closure       null while it is open
     * @param sessions      those cancelled, or that would be; null when pta-booking does not say
     * @param subscriptions those of no use until it is opened again
     * @param invitations   how many they sent whose link works
     * @param keptUntil     the day their name and contact details are erased, were it closed today
     */
    public record Situation(Closure closure, List<Closure.Lost> sessions, List<Subscription> subscriptions, int invitations, LocalDate keptUntil) {
    }

    public Uni<Situation> situation(CustomerId id) {
        return customerService.findOne(id).flatMap(client -> client.closed()
                ? Uni.createFrom().item(situation(client, client.closure().bookingTold() ? client.closure().cancelled() : null, 0))
                : invitations.openOf(id).flatMap(sent -> bookings.toCome(id)
                        .map(all -> all.stream().map(b -> lost(b, client)).toList())
                        .ifNoItem().after(PATIENCE).fail()
                        .onFailure().recoverWithItem(f -> {
                            LOG.warnf("What closing the account of %s cancels is not known: %s", id.id(), f.getMessage());
                            return null;
                        })
                        .map(sessions -> situation(client, sessions, sent.size()))));
    }

    private Situation situation(Customer client, List<Closure.Lost> sessions, int invitations) {
        var closure = client.closed() ? client.closure() : null;
        return new Situation(closure, sessions, ofUse(client), invitations, keptUntil(closure == null ? Instant.now() : closure.at()));
    }

    /** Those not over nor used up, the one ending first first. */
    private static List<Subscription> ofUse(Customer client) {
        var today = LocalDate.now();
        return client.subscriptions().stream()
                .filter(s -> s.state().validity().to() == null || !s.state().validity().to().isBefore(today))
                .filter(s -> unlimited(s) || s.state().credits() > 0)
                .sorted(Comparator.comparing(s -> s.state().validity().to(), Comparator.nullsLast(Comparator.naturalOrder())))
                .toList();
    }

    private LocalDate keptUntil(Instant closed) {
        return closed.atZone(News.ZONE).toLocalDate().plus(kept);
    }

    /** Closed already: nothing changes, whoever asks. */
    public Uni<Situation> close(CustomerId id, Closure.By by) {
        return customerService.findOne(id)
                .flatMap(x -> customers.change(id, c -> c.close(by, now())))
                .flatMap(x -> settledSoon(id))
                .flatMap(x -> situation(id));
    }

    /** Who closes waits for a few seconds at most: the rest goes on without them. */
    private Uni<Void> settledSoon(CustomerId id) {
        var business = tenant.current();
        var settling = tenants.run(business, () -> settle(id)).subscribeAsCompletionStage();
        // one of its own: giving up waiting stops nothing
        return Uni.createFrom().completionStage(() -> settling.thenApply(x -> x))
                .ifNoItem().after(PATIENCE).recoverWithItem(false)
                .replaceWithVoid();
    }

    /** What the owner closed, only the owner opens again. */
    public Uni<Void> reopen(CustomerId id, Closure.By by) {
        return customerService.findOne(id)
                .flatMap(x -> customers.change(id, c -> c.reopen(by, now())))
                .replaceWithVoid();
    }

    /** Asks again, in every business, who has not answered yet; how many closings are settled by now. */
    public Uni<Integer> settle() {
        return customers.closuresToSettle().flatMap(all -> Multi.createFrom().iterable(all)
                .onItem().transformToUniAndConcatenate(c -> tenants.run(TenantId.of(c.business()), () -> settle(c.customer())))
                .collect().asList().map(l -> (int) l.stream().filter(settled -> settled).count()));
    }

    private static final class Taken extends RuntimeException {
        Taken() {
            super("settled, or being settled by another", null, false, false);
        }
    }

    /** One that does not answer keeps the other from being asked no more than the client from being served. */
    private Uni<Boolean> settle(CustomerId id) {
        var now = now();
        return customers.change(id, c -> {
                    if (c.closure() == null || !c.closure().toSettle(now)) throw new Taken();
                    return c.settling(c.closure().at(), closure -> closure.trying(now));
                })
                .flatMap(client -> {
                    var closure = client.closure();
                    return asked(id, "invitations", !client.closed(), () -> invitations.cancelThoseOf(id).replaceWithVoid())
                            .flatMap(x -> asked(id, "pta-booking", closure.bookingTold(), () -> bookings.cancel(id, closure.until(now))
                                    .flatMap(all -> settling(id, closure, c -> c.bookingKnows(all.stream().map(b -> lost(b, client)).toList())))))
                            .flatMap(x -> asked(id, "pta-training", closure.trainingTold(), () -> answers.erase(id, closure.until(now))
                                    .flatMap(y -> settling(id, closure, Closure::trainingKnows))));
                })
                .flatMap(x -> customerService.findOne(id))
                .flatMap(client -> asked(id, "the e-mail", client.closure().mailed() || !client.closure().bookingTold() || !client.closure().trainingTold(),
                        () -> tell(client, now).flatMap(y -> settling(id, client.closure(), Closure::customerKnows))))
                .flatMap(x -> customerService.findOne(id)).map(client -> client.closure().settled())
                .onFailure(Taken.class).recoverWithItem(true)
                .onFailure().invoke(f -> LOG.errorf(f, "The closing of %s could not be settled", id.id()))
                .onFailure().recoverWithItem(false);
    }

    /** Left to the next time when it fails. */
    private static Uni<Void> asked(CustomerId id, String whom, boolean done, java.util.function.Supplier<Uni<Void>> work) {
        return done ? Uni.createFrom().voidItem() : Uni.createFrom().deferred(work::get).onFailure().recoverWithUni(f -> {
            LOG.warnf("The closing of %s is still to be told (%s): %s", id.id(), whom, f.getMessage());
            return Uni.createFrom().voidItem();
        });
    }

    private Uni<Void> settling(CustomerId id, Closure closure, UnaryOperator<Closure> change) {
        return customers.change(id, c -> c.settling(closure.at(), change)).replaceWithVoid();
    }

    /** Nothing leaves once it is of no use, nor from a demonstration business. */
    private Uni<Void> tell(Customer client, Instant now) {
        var address = client.state().emailAddress() == null ? null : client.state().emailAddress().address();
        if (address == null || !client.closure().toMail(now)) return Uni.createFrom().voidItem();
        return directory.current().flatMap(business -> {
            if (business.demo() || business.host() == null) return Uni.createFrom().voidItem();
            var language = business.languageOf(client.state().language());
            return Multi.createFrom().iterable(client.closure().cancelled())
                    .onItem().transformToUniAndConcatenate(s -> titled(s, language))
                    .collect().asList()
                    .flatMap(all -> mail.send(new ClosureMail.Letter(language, client.closure().by(), all, keptUntil(client.closure().at())), address, business));
        });
    }

    /** With its article's name in the language; as it is when pta-shopping does not answer. */
    private Uni<Closure.Lost> titled(Closure.Lost s, String language) {
        if (s.article() == null) return Uni.createFrom().item(s);
        return catalogue.sessionOf(new ArticleId(s.article())).onFailure().recoverWithItem(ArticleCatalogue.SessionTerms.UNKNOWN)
                .map(article -> new Closure.Lost(s.article(), article.title(s.title(), language), s.start(), s.stop(), s.given()));
    }

    private static Closure.Lost lost(ClientBookings.Booking b, Customer client) {
        var included = b.subscription() != null && client.subscriptions().stream().anyMatch(s -> s.id().id().equals(b.subscription()) && unlimited(s));
        return new Closure.Lost(b.article(), b.title(), b.start(), b.stop(), switch (b.given()) {
            case PASS -> included ? Closure.Given.INCLUDED : Closure.Given.PASS;
            case TOO_LATE -> included ? Closure.Given.INCLUDED : Closure.Given.TOO_LATE;
            case PAYMENT -> Closure.Given.PAYMENT;
            case NOT_CHARGED -> Closure.Given.NOT_CHARGED;
        });
    }

    private static boolean unlimited(Subscription s) {
        return s.state().quota() == null || s.state().quota().max() == null;
    }

    private static Instant now() {
        // as stored: its closing is recognised by it
        return Instant.now().truncatedTo(ChronoUnit.MILLIS);
    }
}
