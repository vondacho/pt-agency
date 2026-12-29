package ch.obya.pta.invoicing.infrastructure.messaging;

import java.time.Duration;
import java.util.List;
import java.util.stream.StreamSupport;

import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;
import jakarta.interceptor.Interceptor;

import org.eclipse.microprofile.reactive.messaging.Message;
import org.jboss.logging.Logger;

import io.nats.client.api.ConsumerConfiguration;
import io.quarkiverse.reactive.messaging.nats.jetstream.client.Client;
import io.quarkiverse.reactive.messaging.nats.jetstream.client.message.MessageMetadata;
import io.quarkus.runtime.StartupEvent;
import io.smallrye.common.annotation.Identifier;

/**
 * A message that could not be applied is given again until it is, as long as JetStream keeps it (14 days): soon at first,
 * then less and less often, each hour at the least.
 */
@ApplicationScoped
public class Redelivery {

    private static final Logger LOG = Logger.getLogger(Redelivery.class);

    static final String STREAM = "PTA_BOOKING";
    static final String CONSUMER = "pta-invoicing";

    private static final List<Duration> WAITS = List.of(Duration.ofSeconds(30), Duration.ofMinutes(1), Duration.ofMinutes(5),
            Duration.ofMinutes(15), Duration.ofHours(1));

    @Inject
    @Identifier("default")
    Client client;

    /** How long JetStream waits before it gives the message again. */
    static Duration after(Message<?> message) {
        var given = StreamSupport.stream(message.getMetadata().spliterator(), false)
                .filter(MessageMetadata.class::isInstance).mapToInt(m -> ((MessageMetadata) m).deliveredCount()).findFirst().orElse(1);
        return WAITS.get(Math.clamp(given - 1, 0, WAITS.size() - 1));
    }

    /** After the extension declared what is missing. */
    void onStart(@Observes @Priority(Interceptor.Priority.LIBRARY_AFTER) StartupEvent started) {
        unlimited();
    }

    /**
     * JetStream gives a message as often as its consumer said when it was created: 5 times, before 2026-12-29. The extension
     * never changes a consumer that exists: it is done here. Where the consumer stands in the stream does not change.
     */
    void unlimited() {
        try {
            var consumers = client.nativeConnection().jetStreamManagement();
            var known = consumers.getConsumerInfo(STREAM, CONSUMER).getConsumerConfiguration();
            if (known.getMaxDeliver() < 1) return;
            consumers.addOrUpdateConsumer(STREAM, ConsumerConfiguration.builder(known).maxDeliver(-1).build());
            LOG.infof("%s: a message is given until it is applied, no longer %d times", CONSUMER, known.getMaxDeliver());
        } catch (Exception e) {
            LOG.errorf(e, "%s still gives a message up after a few times", CONSUMER);
        }
    }
}
