package ch.obya.pta.customer.application;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.regex.Pattern;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import org.jboss.logging.Logger;

import io.smallrye.mutiny.Multi;
import io.smallrye.mutiny.Uni;

import ch.obya.pta.common.domain.util.Problem;
import ch.obya.pta.customer.application.BusinessDirectory.Business;
import ch.obya.pta.customer.domain.aggregate.Customer;
import ch.obya.pta.customer.domain.aggregate.Gift;
import ch.obya.pta.customer.domain.aggregate.Invitation.Inviter;
import ch.obya.pta.customer.domain.repository.CustomerRepository;
import ch.obya.pta.customer.domain.repository.GiftRepository;
import ch.obya.pta.customer.domain.util.CustomerProblem;
import ch.obya.pta.customer.domain.vo.ArticleId;
import ch.obya.pta.customer.domain.vo.CustomerId;
import ch.obya.pta.customer.domain.vo.EmailAddress;

/**
 * Gifts: a pass or a subscription offered to an e-mail address, by a link that works once. The owner's leaves at once,
 * free; anyone else's waits for its payment, which pta-invoicing takes and tells ({@link #paid}). Whoever has the link,
 * a new customer or not, gets the subscription from the day they use it.
 */
@ApplicationScoped
public class GiftService {

    private static final Logger LOG = Logger.getLogger(GiftService.class);

    /** Gifts one person may leave unpaid in 24 hours. */
    static final int MOST_UNPAID = 10;

    /** A payment by reference (Multibanco) comes within 7 days; what is not paid after this is removed. */
    static final Duration PAYABLE = Duration.ofDays(8);

    /** What a mail program would turn into a link. */
    private static final Pattern LINK = Pattern.compile(
            "://|\\bwww\\.|\\b[a-z0-9-]{2,}\\.(com|net|org|info|biz|ch|li|fr|de|at|it|es|pt|eu|uk|io|app|shop|site|online|xyz|top|link|ru|cn)\\b",
            Pattern.CASE_INSENSITIVE);

    @Inject
    GiftRepository gifts;
    @Inject
    CustomerRepository customers;
    @Inject
    CustomerService customerService;
    @Inject
    InvitationService invitations;
    @Inject
    RewardService rewards;
    @Inject
    ArticleCatalogue catalogue;
    @Inject
    BusinessDirectory directory;
    @Inject
    GiftMail mail;

    /** Why nobody can offer. */
    public enum Obstacle {DEMO, NO_SITE}

    /**
     * What the link's page shows.
     *
     * @param giver    their first name
     * @param language the one the e-mail was written in
     * @param message  only while the link works
     */
    public record Offer(Gift.State state, String giver, String language, String message, Gift.Item item, Instant expiresAt) {
    }

    /** @param customer whose it is, once used */
    public record Followed(Gift gift, Customer customer) {
    }

    /** Null when gifts are possible. */
    public Uni<Obstacle> obstacle() {
        return directory.current().map(GiftService::obstacle);
    }

    /**
     * Offers the article: the owner's is sent at once, and not kept if the mail server refuses it; anyone else's waits
     * for its payment. {@code language}: the e-mail's, the business's default when it does not offer it.
     */
    public Uni<Gift> offer(String emailAddress, String language, String message, UUID article, Inviter by) {
        var address = address(emailAddress);
        var words = message(message);
        var now = now();
        return business().flatMap(business -> mayOffer(by, now)
                .flatMap(x -> catalogue.termsOf(new ArticleId(article)))
                .invoke(terms -> {
                    if (!terms.giftable()) throw CustomerProblem.NotGiftable.toException(terms.name()).get();
                })
                .flatMap(terms -> rewards.promised(by, article, terms).flatMap(reward -> named(by).map(giver -> Gift.offer(address, giver,
                        business.languages().contains(language) ? language : business.defaultLanguage(), words,
                        new Gift.Item(article, terms.name(), terms.duration().toString(), terms.quota() == null ? null : terms.quota().max()), reward, now))))
                .call(gifts::add)
                .flatMap(gift -> by.kind() != Inviter.Kind.OWNER ? Uni.createFrom().item(gift)
                        : send(gift.id(), business, (g, hash) -> g.send(hash, null, now()))
                                .onFailure().call(f -> gifts.remove(gift.id()))));
    }

    /**
     * The gift was paid with {@code payment}: its link leaves. Idempotent, a payment is told more than once; when the
     * mail server refuses it, to be told again.
     */
    public Uni<Gift> paid(UUID id, String payment) {
        return one(id).flatMap(gift -> {
            if (payment.equals(gift.payment()) && (gift.mailed() || gift.status() != Gift.Status.SENT)) return Uni.createFrom().item(gift);
            return directory.current().flatMap(business -> send(id, business, (g, hash) -> g.send(hash, payment, now())));
        });
    }

    /**
     * Sends another link, to {@code emailAddress} if given; the former no longer works, unless the mail server refuses
     * the new one.
     *
     * @param giver only one of theirs; null: anyone's
     */
    public Uni<Gift> sendAgain(UUID id, String emailAddress, String giver) {
        var address = emailAddress == null || emailAddress.isBlank() ? null : address(emailAddress);
        return theirs(id, giver).flatMap(former -> business().flatMap(business -> underDailyLimit(now())
                .flatMap(x -> send(id, business, (g, hash) -> g.sendAgain(hash, address == null ? g.address() : address, now())))
                // nothing left: the link they have works still
                .onFailure(f -> f instanceof Problem.Exception p && CustomerProblem.GiftNotSent.name().equals(p.code()) && former.mailed())
                .call(f -> gifts.change(id, g -> g.status() == Gift.Status.SENT ? former : g))));
    }

    /**
     * Cancels a gift not used yet: its link no longer works.
     *
     * @param giver only one of theirs, not paid: a payment is given back by the owner (pta-invoicing); null: anyone's
     */
    public Uni<Gift> cancel(UUID id, String giver) {
        return theirs(id, giver).flatMap(x -> gifts.change(id, g -> {
            if (giver != null && g.payment() != null && g.status() != Gift.Status.CANCELLED) throw CustomerProblem.GiftPaid.toException().get();
            return g.cancel(now());
        }));
    }

    public Uni<Gift> one(UUID id) {
        return gifts.findOne(id).onItem().ifNull().failWith(unknown());
    }

    /**
     * The gifts, the latest first, with whose they are.
     *
     * @param giver only theirs; null: everyone's
     */
    public Uni<List<Followed>> offered(String giver) {
        return (giver == null ? gifts.all() : gifts.givenBy(giver))
                .flatMap(all -> Multi.createFrom().iterable(all)
                        .onItem().transformToUniAndConcatenate(g -> g.usedBy() == null
                                ? Uni.createFrom().item(new Followed(g, null))
                                : customers.findOne(new CustomerId(g.usedBy())).map(c -> new Followed(g, c)))
                        .collect().asList());
    }

    /** What the link of {@code token} gives. */
    public Uni<Offer> lookUp(String token) {
        return byToken(token).map(g -> {
            var state = g.state(now());
            return new Offer(state, g.giver().name(), g.language(), state == Gift.State.SENT ? g.message() : null, g.item(), g.expiresAt());
        });
    }

    /**
     * The customer uses the link: the subscription is theirs from today, or from the day after the one they hold for the
     * same article. The link is taken first, so that nobody else uses it; interrupted then, the same customer asks again.
     * The client who offered it to a new one has their reward too.
     */
    public Uni<Gift> accept(String token, CustomerId customer) {
        return byToken(token).flatMap(found -> found.usedBy(customer.id()) && found.given() ? Uni.createFrom().item(found)
                : customerService.findOne(customer)
                        .invoke(Customer::open)
                        .flatMap(c -> gifts.change(found.id(), g -> g.use(customer.id(), c.newcomer(), now())))
                        .flatMap(taken -> customerService.receive(customer, taken).flatMap(x -> rewards.used(taken)))
                        .flatMap(x -> gifts.change(found.id(), Gift::markGiven)));
    }

    /** Forgets the addresses and messages of the links no longer working, and removes what was never paid (each day). */
    public Uni<Integer> forget() {
        return gifts.forgetAddresses(now()).flatMap(n -> gifts.removeUnpaid(now().minus(PAYABLE)).map(m -> n + m));
    }

    private interface Sending {
        Gift apply(Gift gift, String tokenHash);
    }

    /** Takes note of the link, sends it, then of what became of it. */
    private Uni<Gift> send(UUID id, Business business, Sending change) {
        var token = Links.token();
        var hash = Links.hash(token);
        return gifts.change(id, g -> change.apply(g, hash)).onItem().ifNull().failWith(unknown())
                .flatMap(gift -> Uni.createFrom().deferred(() -> mail.send(gift, token, business))
                        .onFailure().recoverWithUni(f -> {
                            LOG.errorf(f, "Gift %s could not be sent", id);
                            return gifts.change(id, g -> g.sent(hash, false))
                                    .flatMap(x -> Uni.createFrom().failure(CustomerProblem.GiftNotSent.toException().get()));
                        }))
                .flatMap(x -> gifts.change(id, g -> g.sent(hash, true)));
    }

    /** The daily limit is checked before paying: a gift paid is always sent. */
    private Uni<Void> mayOffer(Inviter by, Instant now) {
        if (by.kind() == Inviter.Kind.OWNER) return underDailyLimit(now);
        return gifts.givenBy(by.id())
                .invoke(l -> {
                    var since = now.minus(Duration.ofDays(1));
                    if (l.stream().filter(g -> g.status() == Gift.Status.UNPAID && g.createdAt().isAfter(since)).count() >= MOST_UNPAID) {
                        throw CustomerProblem.GiftLimitReached.toException("%d not paid".formatted(MOST_UNPAID)).get();
                    }
                })
                .flatMap(l -> underDailyLimit(now));
    }

    private Uni<Void> underDailyLimit(Instant now) {
        return invitations.sentToday(now).invoke(n -> {
            if (n >= InvitationService.MOST_PER_DAY) {
                throw CustomerProblem.GiftLimitReached.toException("%d e-mails a day".formatted(InvitationService.MOST_PER_DAY)).get();
            }
        }).replaceWithVoid();
    }

    /** A client by the first name the business knows. */
    private Uni<Inviter> named(Inviter by) {
        return !by.customer() ? Uni.createFrom().item(by)
                : customerService.findOne(new CustomerId(UUID.fromString(by.id()))).invoke(Customer::open)
                        .map(c -> new Inviter(by.kind(), by.id(), c.state().person().firstName().content()));
    }

    private Uni<Gift> theirs(UUID id, String giver) {
        return one(id).invoke(g -> {
            if (giver != null && !giver.equals(g.giver().id())) throw unknown().get();
        });
    }

    private Uni<Business> business() {
        return directory.current().invoke(b -> {
            var obstacle = obstacle(b);
            if (obstacle != null) throw CustomerProblem.GiftsUnavailable.toException(obstacle).get();
        });
    }

    private static Obstacle obstacle(Business business) {
        return business.demo() ? Obstacle.DEMO : business.host() == null ? Obstacle.NO_SITE : null;
    }

    private static String address(String typed) {
        return new EmailAddress(typed == null ? "" : typed.strip().toLowerCase(Locale.ROOT)).checked().address();
    }

    /** Plain words: nothing a mail program makes a link of. */
    private static String message(String typed) {
        if (typed == null || typed.isBlank()) return null;
        var words = typed.replace("\r\n", "\n").replaceAll("[\\p{Cntrl}&&[^\n]]", " ").strip().replaceAll("\n{3,}", "\n\n");
        if (words.codePointCount(0, words.length()) > Gift.LONGEST_MESSAGE) {
            throw CustomerProblem.GiftMessageInvalid.toException("at most %d characters".formatted(Gift.LONGEST_MESSAGE)).get();
        }
        if (LINK.matcher(words).find()) throw CustomerProblem.GiftMessageInvalid.toException("no links").get();
        return words;
    }

    private Uni<Gift> byToken(String token) {
        if (token == null || token.isBlank()) throw unknown().get();
        return gifts.byToken(Links.hash(token)).onItem().ifNull().failWith(unknown());
    }

    private static Supplier<Problem.Exception> unknown() {
        return CustomerProblem.GiftUnknown.toException();
    }

    private static Instant now() {
        return Instant.now().truncatedTo(ChronoUnit.SECONDS);
    }
}
