package ch.obya.pta.customer.application;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.stream.Collectors;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.jboss.logging.Logger;

import io.smallrye.mutiny.Multi;
import io.smallrye.mutiny.Uni;

import ch.obya.pta.common.domain.util.Problem;
import ch.obya.pta.common.tenant.TenantContext;
import ch.obya.pta.customer.application.BusinessDirectory.Business;
import ch.obya.pta.customer.domain.aggregate.Customer;
import ch.obya.pta.customer.domain.aggregate.Invitation;
import ch.obya.pta.customer.domain.aggregate.Invitation.Inviter;
import ch.obya.pta.customer.domain.repository.CustomerRepository;
import ch.obya.pta.customer.domain.repository.GiftRepository;
import ch.obya.pta.customer.domain.repository.InvitationRepository;
import ch.obya.pta.customer.domain.util.CustomerProblem;
import ch.obya.pta.customer.domain.vo.ArticleId;
import ch.obya.pta.customer.domain.vo.CustomerId;
import ch.obya.pta.customer.domain.vo.EmailAddress;
import ch.obya.pta.customer.domain.vo.InvitationSettings;
import ch.obya.pta.customer.domain.vo.SubscriptionId;

/**
 * Invitations: a link sent to an e-mail address, with which one person registers as a new client and gets a free pass
 * for one session of their choice. Who works for the business may send another link to an address, which cancels the
 * former; clients, if the owner lets them, only invite an address without an invitation, or whose invitations were all
 * cancelled, and never the same one twice. Everyone but the owner invites a
 * few people a year, as many as the owner decided.
 */
@ApplicationScoped
public class InvitationService {

    private static final Logger LOG = Logger.getLogger(InvitationService.class);

    /** The e-mails a business may send in 24 hours, invitations and gifts, whoever sends them. */
    static final int MOST_PER_DAY = 50;

    /** The years invitations are counted in. */
    private static final ZoneId ZONE = ZoneId.of("Europe/Zurich");

    @Inject
    InvitationRepository invitations;
    @Inject
    GiftRepository gifts;
    @Inject
    CustomerRepository customers;
    @Inject
    CustomerService customerService;
    @Inject
    ArticleCatalogue catalogue;
    @Inject
    BusinessDirectory directory;
    @Inject
    InvitationMail mail;
    @Inject
    TenantContext tenant;
    @ConfigProperty(name = "pta.invitation.hash-key")
    String hashKey;

    /** Why nobody can invite. */
    public enum Obstacle {DEMO, NO_SESSION, NO_SITE}

    /** @param obstacle null when invitations are possible */
    public record Situation(InvitationSettings settings, Obstacle obstacle) {
    }

    /**
     * What an invited person is shown.
     *
     * @param language the one their e-mail was written in
     */
    public record Offer(Invitation.State state, String inviter, String language, List<UUID> sessions) {
    }

    /** @param customer who registered with it, when they did */
    public record Followed(Invitation invitation, Customer customer) {
    }

    public Uni<Situation> situation() {
        return invitations.settings().flatMap(s -> directory.current().map(b -> new Situation(s, obstacle(s, b))));
    }

    /** What the owner decides: every article offered must be a session. */
    public Uni<Situation> decide(InvitationSettings settings) {
        return Multi.createFrom().iterable(settings.sessions())
                .onItem().transformToUniAndConcatenate(id -> catalogue.termsOf(new ArticleId(id)).invoke(terms -> {
                    if (!terms.session()) throw CustomerProblem.NotASession.toException(terms.name()).get();
                }))
                .collect().asList()
                .flatMap(x -> invitations.save(settings))
                .flatMap(x -> situation());
    }

    /**
     * The invitations sent, the latest first, with who registered.
     *
     * @param inviter only theirs; null: everyone's
     */
    public Uni<List<Followed>> sent(String inviter) {
        return (inviter == null ? invitations.all() : invitations.sentBy(inviter))
                .flatMap(all -> Multi.createFrom().iterable(all)
                        .onItem().transformToUniAndConcatenate(i -> i.usedBy() == null
                                ? Uni.createFrom().item(new Followed(i, null))
                                : customers.findOne(new CustomerId(i.usedBy())).map(c -> new Followed(i, c)))
                        .collect().asList());
    }

    /** How many more people they may invite this year; null: no limit; 0 when nobody can invite, or clients may not. */
    public Uni<Integer> left(Inviter.Kind kind, String id) {
        return situation().flatMap(s -> {
            if (s.obstacle() != null || kind == Inviter.Kind.CUSTOMER && !s.settings().clientsMayInvite()) return Uni.createFrom().item(0);
            var perYear = s.settings().perYear(kind);
            return perYear == null ? Uni.createFrom().nullItem() : invitedThisYear(kind, id).map(l -> Math.max(0, perYear - l.size()));
        });
    }

    /**
     * Sends an invitation. {@code language}: the e-mail's, the business's default when it does not offer it. An
     * invitation the mail server refuses is not kept, and what it replaced works again.
     */
    public Uni<Invitation> invite(String emailAddress, String language, Inviter by) {
        var address = new EmailAddress(emailAddress == null ? "" : emailAddress.strip().toLowerCase(Locale.ROOT)).checked().address();
        var now = now();
        return situationToInvite().flatMap(possible -> inviter(by, addressKey(address), possible.settings())
                .flatMap(inviter -> check(address, inviter, now)
                        .flatMap(former -> {
                            var token = Links.token();
                            var business = possible.business();
                            var invitation = Invitation.send(Links.hash(token), addressKey(address), address, inviter,
                                    business.languages().contains(language) ? language : business.defaultLanguage(),
                                    possible.settings().sessions(), now);
                            return replace(former, invitation)
                                    .flatMap(x -> Uni.createFrom().deferred(() -> mail.send(invitation, token, business))
                                            .onFailure().recoverWithUni(f -> undo(former, invitation, f)))
                                    .replaceWith(invitation);
                        })));
    }

    /**
     * Cancels an open invitation.
     *
     * @param inviter only one of theirs; null: anyone's
     */
    public Uni<Invitation> cancel(UUID id, String inviter) {
        return invitations.change(id, i -> {
            if (inviter != null && !inviter.equals(i.inviter().id())) throw unknown().get();
            return i.cancel();
        }).onItem().ifNull().failWith(unknown());
    }

    /** The invitations the client sent that nobody used yet: they no longer work. How many there were. */
    Uni<Integer> cancelThoseOf(CustomerId client) {
        return openOf(client).call(open -> each(open, Invitation::cancel)).map(List::size);
    }

    /** The invitations the client sent whose link still works. */
    Uni<List<Invitation>> openOf(CustomerId client) {
        return invitations.sentBy(client.id().toString())
                .map(l -> l.stream().filter(i -> i.inviter().customer() && i.state(now()) == Invitation.State.SENT).toList());
    }

    /** What the link of {@code token} offers; its sessions only while it works. */
    public Uni<Offer> lookUp(String token) {
        return byToken(token).flatMap(i -> invitations.settings().map(s -> {
            var state = i.state(now());
            return new Offer(state, i.inviter().name(), i.language(), state == Invitation.State.SENT ? offered(i, s) : List.of());
        }));
    }

    /**
     * The customer uses the link: a free pass for the session, once per invitation. The link is taken first, so that
     * nobody else uses it; when the pass could not be given then (pta-shopping down), the same customer asks again.
     *
     * @param registering the customer registers right now: only then is an open invitation theirs to take
     */
    public Uni<Invitation> accept(String token, CustomerId customer, UUID session, boolean registering) {
        return byToken(token).flatMap(found -> {
            var theirs = found.usedBy(customer.id());
            if (!registering && !theirs) throw CustomerProblem.InvitationForNewClients.toException().get();
            if (theirs && found.passGiven()) return Uni.createFrom().item(found);
            return invitations.settings()
                    .invoke(s -> {
                        if (!offered(found, s).contains(session)) throw CustomerProblem.SessionNotOffered.toException().get();
                    })
                    .flatMap(s -> customerService.findOne(customer))
                    .flatMap(c -> {
                        // given before the interruption, not written down
                        if (theirs && holdsFreePass(c, found.session())) return given(found);
                        return invitations.change(found.id(), i -> i.use(customer.id(), session, now()))
                                .flatMap(taken -> taken.passGiven() ? Uni.createFrom().item(taken)
                                        : customerService.offerSession(customer, new ArticleId(session),
                                                new SubscriptionId(taken.id()), false).flatMap(p -> given(taken)));
                    });
        });
    }

    /** The e-mails the business sent in the last 24 hours. */
    Uni<Long> sentToday(Instant now) {
        var since = now.minus(Duration.ofDays(1));
        return invitations.countSince(since).flatMap(n -> gifts.countSentSince(since).map(m -> n + m));
    }

    /** Forgets the addresses of the links no longer working, for every business (each day). */
    public Uni<Integer> forgetAddresses() {
        return invitations.forgetAddresses(now());
    }

    private record Possible(InvitationSettings settings, Business business) {
    }

    private Uni<Possible> situationToInvite() {
        return invitations.settings().flatMap(s -> directory.current().map(b -> {
            var obstacle = obstacle(s, b);
            if (obstacle != null) throw CustomerProblem.InvitationsUnavailable.toException(obstacle).get();
            return new Possible(s, b);
        }));
    }

    private static Obstacle obstacle(InvitationSettings settings, Business business) {
        if (business.demo()) return Obstacle.DEMO;
        if (business.host() == null) return Obstacle.NO_SITE;
        return settings.sessions().isEmpty() ? Obstacle.NO_SESSION : null;
    }

    /**
     * Who invites, if they have invitations left: another link to someone they invited this year does not count again. A
     * client, by the first name the business knows, only if clients may invite.
     */
    private Uni<Inviter> inviter(Inviter by, String addressKey, InvitationSettings settings) {
        if (by.customer() && !settings.clientsMayInvite()) throw CustomerProblem.ClientsMayNotInvite.toException().get();
        var known = !by.customer() ? Uni.createFrom().item(by)
                : customerService.findOne(new CustomerId(UUID.fromString(by.id()))).invoke(Customer::open)
                        .map(c -> new Inviter(by.kind(), by.id(), c.state().person().firstName().content()));
        var perYear = settings.perYear(by.kind());
        if (perYear == null) return known;
        return known.flatMap(inviter -> invitedThisYear(by.kind(), by.id()).map(invited -> {
            if (invited.size() >= perYear && !invited.contains(addressKey)) {
                throw CustomerProblem.InvitationLimitReached.toException("%d a year".formatted(perYear)).get();
            }
            return inviter;
        }));
    }

    /** The addresses (their hashes) they invited this year, as this kind of inviter. */
    private Uni<Set<String>> invitedThisYear(Inviter.Kind kind, String id) {
        var year = Instant.now().atZone(ZONE).getYear();
        return invitations.sentBy(id).map(l -> l.stream()
                .filter(i -> i.inviter().kind() == kind && i.sentAt().atZone(ZONE).getYear() == year)
                .map(Invitation::addressKey).collect(Collectors.toSet()));
    }

    /** The invitations sent to the address before, for one it may replace; refused otherwise. */
    private Uni<List<Invitation>> check(String address, Inviter inviter, Instant now) {
        return sentToday(now)
                .invoke(n -> {
                    if (n >= MOST_PER_DAY) throw CustomerProblem.InvitationLimitReached.toException("%d a day".formatted(MOST_PER_DAY)).get();
                })
                .flatMap(n -> customers.knows(address))
                .flatMap(known -> invitations.sentTo(addressKey(address)).map(former -> {
                    // a client is not told which: whether someone is a client is nobody else's business
                    if (inviter.customer() && (known || former.stream().anyMatch(i -> i.closesTo(inviter)))) throw CustomerProblem.AddressNotInvitable.toException().get();
                    if (known || former.stream().anyMatch(i -> i.status() == Invitation.Status.USED)) {
                        throw CustomerProblem.AlreadyClient.toException().get();
                    }
                    return former.stream().filter(i -> i.status() == Invitation.Status.SENT).toList();
                }));
    }

    private Uni<Void> replace(List<Invitation> former, Invitation invitation) {
        return each(former, Invitation::cancel)
                .flatMap(x -> invitations.add(invitation))
                .invoke(added -> {
                    if (!added) {
                        throw (invitation.inviter().customer() ? CustomerProblem.AddressNotInvitable : CustomerProblem.InvitationAlreadySent)
                                .toException().get();
                    }
                })
                .replaceWithVoid();
    }

    private Uni<Void> undo(List<Invitation> former, Invitation invitation, Throwable failure) {
        LOG.errorf(failure, "Invitation %s could not be sent", invitation.id());
        return invitations.remove(invitation.id())
                .flatMap(x -> each(former, Invitation::reopen))
                .flatMap(x -> Uni.createFrom().failure(CustomerProblem.InvitationNotSent.toException().get()));
    }

    private Uni<Void> each(List<Invitation> some, java.util.function.UnaryOperator<Invitation> change) {
        return Multi.createFrom().iterable(some)
                .onItem().transformToUniAndConcatenate(i -> invitations.change(i.id(), change))
                .collect().asList().replaceWithVoid();
    }

    private Uni<Invitation> given(Invitation invitation) {
        return invitations.change(invitation.id(), Invitation::given);
    }

    private static boolean holdsFreePass(Customer customer, UUID session) {
        return customer.subscriptions().stream().anyMatch(s -> s.offered() && s.articleId().id().equals(session));
    }

    /** What the owner offers now; what was offered when it was sent if they no longer offer any. */
    private static List<UUID> offered(Invitation invitation, InvitationSettings settings) {
        return settings.sessions().isEmpty() ? invitation.sessions() : settings.sessions();
    }

    private Uni<Invitation> byToken(String token) {
        if (token == null || token.isBlank()) throw unknown().get();
        return invitations.byToken(Links.hash(token)).onItem().ifNull().failWith(unknown());
    }

    private static Supplier<Problem.Exception> unknown() {
        return CustomerProblem.InvitationUnknown.toException();
    }

    private static Instant now() {
        return Instant.now().truncatedTo(ChronoUnit.SECONDS);
    }

    /** The address's hash, of this business only: nobody can tell from it whether another one invited the address. */
    private String addressKey(String address) {
        try {
            var mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(hashKey.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal((tenant.current().value() + "\n" + address).getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }
}
