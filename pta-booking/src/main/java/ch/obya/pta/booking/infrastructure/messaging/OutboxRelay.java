package ch.obya.pta.booking.infrastructure.messaging;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import org.jboss.logging.Logger;

import io.quarkus.scheduler.Scheduled;
import io.smallrye.mutiny.Multi;
import io.smallrye.mutiny.Uni;

/**
 * Sends again the messages kept in the outbox, in the order they were kept; each one is removed once the broker took
 * it. Consumers apply a message once even if they get it twice.
 */
@ApplicationScoped
public class OutboxRelay {

    private static final Logger LOG = Logger.getLogger(OutboxRelay.class);

    @Inject
    RabbitEventPublisher publisher;

    @Scheduled(every = "${pta.messaging.outbox-retry-every:30s}", concurrentExecution = Scheduled.ConcurrentExecution.SKIP)
    public Uni<Void> flush() {
        return OutboxEntity.<OutboxEntity>listAll(io.quarkus.panache.common.Sort.ascending("keptAt"))
                .onItem().transformToMulti(list -> Multi.createFrom().iterable(list))
                .onItem().transformToUniAndConcatenate(kept -> publisher.send(kept.toMessage())
                        .call(() -> kept.delete())
                        .onFailure().invoke(f -> LOG.debugf("outbox: %s still not sent (%s)", kept.id, f.getMessage()))
                        .onFailure().recoverWithNull())
                .collect().last()
                .replaceWithVoid();
    }
}
