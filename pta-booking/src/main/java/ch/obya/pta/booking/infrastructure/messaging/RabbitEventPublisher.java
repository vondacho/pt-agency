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
import io.smallrye.reactive.messaging.rabbitmq.OutgoingRabbitMQMetadata;

import ch.obya.pta.common.application.EventPublisher;
import ch.obya.pta.common.domain.event.Event;
import ch.obya.pta.common.tenant.TenantContext;

/**
 * Publishes pta-booking's domain events on RabbitMQ (channel {@code booking-events}, exchange {@code pta.booking},
 * routing key: the event's type). A booking never fails because the broker is down: a message that cannot be sent
 * is kept in the outbox and sent again later ({@link OutboxRelay}). Each message names the tenant it happened in.
 */
@ApplicationScoped
public class RabbitEventPublisher implements EventPublisher {

    private static final Logger LOG = Logger.getLogger(RabbitEventPublisher.class);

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

    /** Sends one message, its routing key being its type; completes once the broker confirmed it. */
    Uni<Void> send(BookingEventMessage message) {
        var metadata = OutgoingRabbitMQMetadata.builder()
                .withRoutingKey(message.type())
                .withMessageId(message.id().toString())
                .withContentType("application/json")
                .build();
        return emitter.sendMessage(Message.of(message).addMetadata(metadata));
    }
}
