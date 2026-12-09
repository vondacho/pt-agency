package ch.obya.pta.booking.infrastructure.messaging;

import java.util.Collection;
import java.util.List;
import java.util.Objects;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import org.eclipse.microprofile.reactive.messaging.Channel;
import org.eclipse.microprofile.reactive.messaging.Message;
import org.jboss.logging.Logger;

import io.smallrye.mutiny.Multi;
import io.smallrye.mutiny.Uni;
import io.smallrye.reactive.messaging.MutinyEmitter;
import io.quarkiverse.reactive.messaging.nats.jetstream.client.message.PublishHeaders;

import ch.obya.pta.common.application.EventPublisher;
import ch.obya.pta.common.domain.event.Event;
import ch.obya.pta.common.tenant.TenantContext;

/**
 * Publishes pta-booking's domain events on NATS JetStream (channel {@code booking-events}, stream {@code PTA_BOOKING},
 * subject {@code pta.booking.<the event's type>}, {@code Nats-Msg-Id} the event's id, so that one sent again within
 * the stream's duplicate window is stored once). A booking never fails because NATS is down: a message JetStream did
 * not store is kept in the outbox and sent again later ({@link OutboxRelay}). Each message names the tenant it
 * happened in.
 */
@ApplicationScoped
public class NatsEventPublisher implements EventPublisher {

    private static final Logger LOG = Logger.getLogger(NatsEventPublisher.class);

    /** The stream's subjects: one per event type. */
    static final String SUBJECTS = "pta.booking.";

    @Inject
    @Channel("booking-events")
    MutinyEmitter<BookingEventMessage> emitter;

    @Inject
    TenantContext tenant;

    @Inject
    Outbox outbox;

    @Override
    public Uni<Void> publish(Collection<Event> events) {
        List<BookingEventMessage> messages = events.isEmpty() ? List.of() : events.stream()
                .map(BookingEventMessage::of).filter(Objects::nonNull).map(m -> m.in(tenant.current().value())).toList();
        return Multi.createFrom().iterable(messages)
                .onItem().transformToUniAndConcatenate(message -> send(message)
                        .onFailure().call(f -> {
                            LOG.warnf("event %s %s not sent (%s): kept in the outbox", message.type(), message.id(), f.getMessage());
                            return outbox.keep(message);
                        })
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
