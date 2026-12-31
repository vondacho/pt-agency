package ch.obya.pta.customer.infrastructure;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import org.jboss.logging.Logger;

import io.quarkus.scheduler.Scheduled;
import io.smallrye.mutiny.Uni;

import ch.obya.pta.customer.application.ClosureService;
import ch.obya.pta.customer.application.ErasureService;
import ch.obya.pta.customer.application.GiftService;
import ch.obya.pta.customer.application.InvitationService;
import ch.obya.pta.customer.application.NewsService;
import ch.obya.pta.customer.application.RewardService;

/**
 * Forgets, each day, the addresses of the invitations and gifts whose link no longer works; tells clients their rewards, and the news
 * of their sessions; asks again who has a part in closing an account; and forgets, each day, who left long ago.
 */
@ApplicationScoped
public class InvitationJobs {

    private static final Logger LOG = Logger.getLogger(InvitationJobs.class);

    @Inject
    InvitationService service;
    @Inject
    GiftService gifts;
    @Inject
    RewardService rewards;
    @Inject
    NewsService news;
    @Inject
    ClosureService closures;
    @Inject
    ErasureService erasures;

    @Scheduled(identity = "forget-invited-addresses", every = "24h", delayed = "5m")
    Uni<Void> forgetAddresses() {
        return service.forgetAddresses()
                .invoke(n -> LOG.infof("Addresses of invitations forgotten: %d", n))
                .replaceWithVoid();
    }

    @Scheduled(identity = "forget-gifts", every = "24h", delayed = "6m")
    Uni<Void> forgetGifts() {
        return gifts.forget()
                .invoke(n -> LOG.infof("Gifts forgotten or never paid: %d", n))
                .replaceWithVoid();
    }

    @Scheduled(identity = "tell-rewards", every = "1m", delayed = "1m", concurrentExecution = Scheduled.ConcurrentExecution.SKIP)
    Uni<Void> tellRewards() {
        return rewards.tell().replaceWithVoid();
    }

    @Scheduled(identity = "tell-news", every = "1m", delayed = "30s", concurrentExecution = Scheduled.ConcurrentExecution.SKIP)
    Uni<Void> tellNews() {
        return news.tell().replaceWithVoid();
    }

    /** Who did not answer when a client's account was closed is asked again. */
    @Scheduled(identity = "settle-closures", every = "1m", delayed = "45s", concurrentExecution = Scheduled.ConcurrentExecution.SKIP)
    Uni<Void> settleClosures() {
        return closures.settle().replaceWithVoid();
    }

    /** Who closed their account two years ago. */
    @Scheduled(identity = "forget-former-clients", every = "24h", delayed = "8m", concurrentExecution = Scheduled.ConcurrentExecution.SKIP)
    Uni<Void> forgetFormerClients() {
        return erasures.forget()
                .invoke(n -> LOG.infof("Former clients forgotten: %d", n))
                .replaceWithVoid();
    }

    @Scheduled(identity = "forget-news", every = "24h", delayed = "7m")
    Uni<Void> forgetNews() {
        return news.forget().replaceWithVoid();
    }
}
