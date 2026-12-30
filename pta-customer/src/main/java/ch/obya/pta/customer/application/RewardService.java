package ch.obya.pta.customer.application;

import java.time.Instant;
import java.time.LocalDate;
import java.time.Period;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import org.jboss.logging.Logger;

import io.smallrye.mutiny.Multi;
import io.smallrye.mutiny.Uni;

import ch.obya.pta.common.domain.util.Problem;
import ch.obya.pta.common.tenant.TenantId;
import ch.obya.pta.common.tenant.Tenants;
import ch.obya.pta.customer.domain.aggregate.Customer;
import ch.obya.pta.customer.domain.aggregate.Gift;
import ch.obya.pta.customer.domain.aggregate.Invitation;
import ch.obya.pta.customer.domain.aggregate.Invitation.Inviter;
import ch.obya.pta.customer.domain.aggregate.Reward;
import ch.obya.pta.customer.domain.entity.Subscription;
import ch.obya.pta.customer.domain.repository.CustomerRepository;
import ch.obya.pta.customer.domain.repository.InvitationRepository;
import ch.obya.pta.customer.domain.repository.RewardRepository;
import ch.obya.pta.customer.domain.util.CustomerProblem;
import ch.obya.pta.customer.domain.vo.ArticleId;
import ch.obya.pta.customer.domain.vo.CustomerId;
import ch.obya.pta.customer.domain.vo.RewardSettings;
import ch.obya.pta.customer.domain.vo.SubscriptionId;

/**
 * Rewards of the clients who bring new ones: a free session of their choice for a friend they invited, once the friend's
 * booking is confirmed; months or sessions for a gift, once a new client used it. Only what the owner decided, once per
 * invitation or gift, and kept whatever the friend does next.
 */
@ApplicationScoped
public class RewardService {

    private static final Logger LOG = Logger.getLogger(RewardService.class);

    @Inject
    RewardRepository rewards;
    @Inject
    InvitationRepository invitations;
    @Inject
    CustomerRepository customers;
    @Inject
    CustomerService customerService;
    @Inject
    ArticleCatalogue catalogue;
    @Inject
    BusinessDirectory directory;
    @Inject
    RewardMail mail;
    @Inject
    Tenants tenants;

    /**
     * @param sessions those to choose from, while it is to be chosen
     * @param client   null when they are no longer one
     * @param friend   the new client; null when they are no longer one
     */
    public record Followed(Reward reward, List<UUID> sessions, Customer client, Customer friend) {
    }

    public Uni<RewardSettings> settings() {
        return rewards.settings();
    }

    /** What the owner decides: months for a subscription, sessions for a pass, both on sale. */
    public Uni<RewardSettings> decide(RewardSettings settings) {
        return Multi.createFrom().iterable(settings.forGifts().entrySet())
                .onItem().transformToUniAndConcatenate(e -> catalogue.termsOf(new ArticleId(e.getKey())).invoke(terms -> {
                    if (!terms.giftable()) throw CustomerProblem.NotGiftable.toException(terms.name()).get();
                    if (unlimited(terms) && e.getValue() > RewardSettings.MOST_MONTHS) {
                        throw CustomerProblem.RewardInvalid.toException("at most %d months".formatted(RewardSettings.MOST_MONTHS)).get();
                    }
                }))
                .collect().asList()
                .flatMap(x -> rewards.save(settings))
                .replaceWith(settings);
    }

    /**
     * The rewards, the latest first.
     *
     * @param client only theirs; null: everyone's
     */
    public Uni<List<Followed>> earned(UUID client) {
        return (client == null ? rewards.all() : rewards.of(client)).flatMap(all -> invitations.settings()
                .flatMap(s -> Multi.createFrom().iterable(all)
                        .onItem().transformToUniAndConcatenate(r -> customers.findOne(new CustomerId(r.client()))
                                .flatMap(c -> customers.findOne(new CustomerId(r.friend()))
                                        .map(f -> new Followed(r, r.state(now()) == Reward.State.TO_CHOOSE ? choices(r, s.sessions()) : List.of(), c, f))))
                        .collect().asList()));
    }

    /** What a gift of the article brings who offers it, for a new client; null: nothing. */
    Uni<Integer> promised(Inviter by, UUID article, ArticleCatalogue.Terms terms) {
        if (!by.customer()) return Uni.createFrom().nullItem();
        return rewards.settings().map(s -> {
            var amount = s.forGifts().get(article);
            // decided while the article had a limit, or before
            return amount != null && unlimited(terms) ? Integer.valueOf(Math.min(amount, RewardSettings.MOST_MONTHS)) : amount;
        });
    }

    /**
     * A booking the customer pays with the subscription was confirmed: if it is the free pass of an invitation a client
     * sent, that client has a session to choose. Idempotent.
     */
    public Uni<Void> booked(CustomerId customer, Subscription subscription) {
        if (!subscription.offered() || subscription.reward()) return Uni.createFrom().voidItem();
        return rewards.settings().flatMap(s -> !s.forInvitations() ? Uni.createFrom().voidItem()
                : customerService.findOne(customer).flatMap(friend -> invitations.usedBy(customer.id()).flatMap(used -> used.stream()
                        .filter(i -> i.inviter().customer() && !i.inviter().id().equals(customer.id().toString()))
                        .filter(i -> gave(i, subscription, friend.subscriptions().stream().anyMatch(p -> p.id().id().equals(i.id()))))
                        .findFirst()
                        .map(this::earn)
                        .orElseGet(() -> Uni.createFrom().voidItem()))));
    }

    /** The pass has the invitation's id, unless given before passes had it. */
    private static boolean gave(Invitation invitation, Subscription pass, boolean holdsPassOfItsOwn) {
        return invitation.id().equals(pass.id().id())
                || pass.articleId().id().equals(invitation.session()) && !holdsPassOfItsOwn;
    }

    private Uni<Void> earn(Invitation invitation) {
        return known(invitation.inviter()).flatMap(client -> client == null ? Uni.createFrom().voidItem()
                : invitations.settings()
                        .flatMap(s -> rewards.add(Reward.session(invitation,
                                s.sessions().isEmpty() ? invitation.sessions() : s.sessions(), now())))
                        .replaceWithVoid());
    }

    /**
     * A customer has the subscription they were offered: if they are a new client, who offered it gets what was announced
     * then. Idempotent.
     */
    Uni<Void> used(Gift gift) {
        if (gift.reward() == null || !gift.broughtNewClient()) return Uni.createFrom().voidItem();
        return known(gift.giver()).flatMap(client -> {
            if (client == null) return Uni.createFrom().voidItem();
            var unlimited = gift.item().sessions() == null;
            var item = new Gift.Item(gift.item().article(), gift.item().name(),
                    unlimited ? Period.ofMonths(gift.reward()).toString() : gift.item().duration(), unlimited ? null : gift.reward());
            return customerService.reward(client.id(), new SubscriptionId(gift.id()), item)
                    .flatMap(earned -> rewards.add(Reward.of(gift, earned.state().validity().from(), earned.state().validity().to(), now())))
                    .replaceWithVoid()
                    // they hold one without an end: no months to add; their friend has theirs all the same
                    .onFailure(f -> f instanceof Problem.Exception p && CustomerProblem.SubscriptionOverlapsExisting.name().equals(p.code()))
                    .recoverWithUni(f -> {
                        LOG.warnf("no reward for gift %s: %s", gift.id(), f.getMessage());
                        return Uni.createFrom().voidItem();
                    });
        });
    }

    /** The client chooses their session: a free pass for it, valid one month from today. */
    public Uni<Reward> choose(UUID id, UUID client, UUID session) {
        return rewards.findOne(id).onItem().ifNull().failWith(unknown()).flatMap(reward -> {
            if (!reward.client().equals(client)) throw unknown().get();
            if (reward.status() == Reward.Status.GIVEN && session.equals(reward.article())) return Uni.createFrom().item(reward);
            if (reward.state(now()) != Reward.State.TO_CHOOSE) throw reward.notOpen(now());
            return invitations.settings()
                    .invoke(s -> {
                        if (!choices(reward, s.sessions()).contains(session)) throw CustomerProblem.SessionNotOffered.toException().get();
                    })
                    // the pass has the reward's id: given once, and the one given is what is written down
                    .flatMap(s -> customerService.offerSession(new CustomerId(client), new ArticleId(session), new SubscriptionId(id), true))
                    .flatMap(pass -> rewards.change(id, r -> r.chosen(pass.articleId().id(), pass.state().validity().from(), pass.state().validity().to())));
        });
    }

    /** Tells their rewards to the clients of every business who were not told; how many. A refused e-mail is tried again. */
    public Uni<Integer> tell() {
        var now = now();
        return rewards.untold(now.minus(Reward.TELLING)).flatMap(untold -> Multi.createFrom().iterable(untold)
                .filter(u -> u.reward().toTell(now))
                .onItem().transformToUniAndConcatenate(u -> tenants.run(TenantId.of(u.business()), () -> tell(u.reward().id(), now))
                        .onFailure().invoke(f -> LOG.errorf(f, "Reward %s could not be told", u.reward().id()))
                        .onFailure().recoverWithItem(false))
                .collect().asList().map(l -> (int) l.stream().filter(told -> told).count()));
    }

    private static final class Taken extends RuntimeException {
        Taken() {
            super("told by another", null, false, false);
        }
    }

    private Uni<Boolean> tell(UUID id, Instant now) {
        return rewards.change(id, r -> {
                    // another instance does
                    if (!r.toTell(now)) throw new Taken();
                    return r.telling(now);
                })
                .flatMap(reward -> customers.findOne(new CustomerId(reward.client()))
                        .flatMap(client -> directory.current().flatMap(business -> {
                            var address = client == null || client.closed() || client.state().emailAddress() == null ? null : client.state().emailAddress().address();
                            return address == null || business.demo() || business.host() == null ? Uni.createFrom().voidItem()
                                    : mail.send(reward, address, business);
                        })))
                .flatMap(x -> rewards.change(id, Reward::told)).replaceWith(true)
                .onFailure(Taken.class).recoverWithItem(false);
    }

    /** What the owner offers now; what they offered when it was earned if they no longer offer any. */
    private static List<UUID> choices(Reward reward, List<UUID> offered) {
        return offered.isEmpty() ? reward.sessions() : offered;
    }

    /** Null when they are no longer a client, or closed their account: nothing is earned meanwhile. */
    private Uni<Customer> known(Inviter client) {
        return customers.findOne(new CustomerId(UUID.fromString(client.id()))).map(c -> c == null || c.closed() ? null : c);
    }

    private static boolean unlimited(ArticleCatalogue.Terms terms) {
        return terms.quota() == null || terms.quota().max() == null;
    }

    private static Supplier<Problem.Exception> unknown() {
        return CustomerProblem.RewardUnknown.toException();
    }

    private static Instant now() {
        return Instant.now().truncatedTo(ChronoUnit.SECONDS);
    }
}
