package ch.obya.pta.booking.infrastructure.messaging;

import java.time.Duration;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.jboss.logging.Logger;

import io.quarkus.scheduler.Scheduled;
import io.smallrye.mutiny.Multi;
import io.smallrye.mutiny.Uni;

/**
 * Sends the messages left in the outbox (the broker was away, or pta-booking stopped before it sent them), in the order they
 * were kept; each one is removed once the broker took it. The newest are left alone: whoever saved them is sending them.
 * Consumers apply a message once even if they get it twice.
 */
@ApplicationScoped
public class OutboxRelay {

    private static final Logger LOG = Logger.getLogger(OutboxRelay.class);

    @Inject
    NatsEventPublisher publisher;

    @Inject
    Outbox outbox;

    @ConfigProperty(name = "pta.messaging.outbox-grace", defaultValue = "10s")
    Duration grace;

    @Scheduled(every = "${pta.messaging.outbox-retry-every:30s}", concurrentExecution = Scheduled.ConcurrentExecution.SKIP)
    public Uni<Void> flush() {
        return outbox.kept(grace)
                .onItem().transformToMulti(list -> Multi.createFrom().iterable(list))
                .onItem().transformToUniAndConcatenate(kept -> publisher.send(kept)
                        .call(() -> outbox.sent(kept.id()))
                        .onFailure().invoke(f -> LOG.debugf("outbox: %s still not sent (%s)", kept.id(), f.getMessage()))
                        .onFailure().recoverWithNull())
                .collect().last()
                .replaceWithVoid();
    }
}
