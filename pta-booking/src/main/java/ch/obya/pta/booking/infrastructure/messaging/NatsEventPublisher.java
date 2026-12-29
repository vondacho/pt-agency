package ch.obya.pta.booking.infrastructure.messaging;

import java.util.Collection;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import org.eclipse.microprofile.reactive.messaging.Channel;
import org.eclipse.microprofile.reactive.messaging.Message;
import org.jboss.logging.Logger;

import io.smallrye.mutiny.Multi;
import io.smallrye.mutiny.Uni;
import io.smallrye.reactive.messaging.MutinyEmitter;
import io.quarkiverse.reactive.messaging.nats.jetstream.client.message.PublishHeaders;

/**
 * Publishes pta-booking's domain events on NATS JetStream (channel {@code booking-events}, stream {@code PTA_BOOKING},
 * subject {@code pta.booking.<the event's type>}, {@code Nats-Msg-Id} the event's id, so that one sent again within
 * the stream's duplicate window is stored once). Each message was saved in the outbox with the change it tells, and stays
 * there until JetStream stored it: neither NATS down nor pta-booking stopping loses one, and no booking fails for it. Each
 * names the tenant it happened in.
 */
@ApplicationScoped
public class NatsEventPublisher {

    private static final Logger LOG = Logger.getLogger(NatsEventPublisher.class);

    /** The stream's subjects: one per event type. */
    static final String SUBJECTS = "pta.booking.";

    @Inject
    @Channel("booking-events")
    MutinyEmitter<BookingEventMessage> emitter;

    @Inject
    Outbox outbox;

    /**
     * Sends the messages, already saved in the outbox; each leaves it once JetStream stored it. Never fails: what could not
     * be sent stays there, for {@link OutboxRelay}.
     */
    public Uni<Void> announce(Collection<BookingEventMessage> messages) {
        return Multi.createFrom().iterable(messages)
                .onItem().transformToUniAndConcatenate(message -> send(message)
                        .call(() -> outbox.sent(message.id()))
                        .onFailure().invoke(f -> LOG.warnf("event %s %s: stays in the outbox (%s)", message.type(), message.id(), f.getMessage()))
                        .onFailure().recoverWithNull())
                .collect().last()
                .replaceWithVoid();
    }

    /** Sends one message on the subject of its type; completes once JetStream stored it. */
    Uni<Void> send(BookingEventMessage message) {
        var headers = PublishHeaders.of(message.id().toString());
        headers.setSubject(subjectOf(message.type()));
        return emitter.sendMessage(Message.of(message).addMetadata(headers));
    }

    /** {@code pta.booking.<type>}: what the consumers filter on. */
    static String subjectOf(String type) {
        return SUBJECTS + type;
    }
}
