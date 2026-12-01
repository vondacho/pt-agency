package ch.obya.pta.customer.infrastructure.messaging;

import java.time.Duration;
import java.time.Instant;
import java.util.Set;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import org.eclipse.microprofile.reactive.messaging.Incoming;
import org.jboss.logging.Logger;

import io.smallrye.mutiny.Uni;
import io.vertx.core.json.JsonObject;

import ch.obya.pta.common.domain.util.Problem;
import ch.obya.pta.customer.application.CustomerService;
import ch.obya.pta.customer.domain.vo.CustomerId;
import ch.obya.pta.customer.domain.vo.SubscriptionId;

/**
 * pta-booking's events about the sessions of a pass: a session booked with it costs a session (SubscriptionCharged),
 * a cancelled one gives it back (SubscriptionCredited). Applied once per session, however often a message comes.
 * A failure of our own (database) is retried; a message that can never be applied fails, and the broker sets it
 * aside (dead-letter queue) rather than giving it again.
 */
@ApplicationScoped
public class BookingEventsConsumer {

    private static final Logger LOG = Logger.getLogger(BookingEventsConsumer.class);

    /** Problems a retry cannot solve: the message goes to the dead-letter queue at once. */
    private static final Set<String> PERMANENT = Set.of("SubscriptionWithoutCredit", "EntityNotFound", "NoCustomer");

    /** pta-booking's message (BookingEventMessage). */
    public record BookingEvent(UUID id, String type, Instant occurredAt, UUID session, UUID participant, UUID subscription) {
    }

    @Inject
    CustomerService service;

    @Incoming("booking-events")
    public Uni<Void> on(JsonObject json) {
        var event = json.mapTo(BookingEvent.class);
        if (event.participant() == null || event.subscription() == null || event.session() == null) {
            LOG.debugf("booking event %s %s: nothing to count", event.type(), event.id());
            return Uni.createFrom().voidItem();
        }
        var customer = new CustomerId(event.participant());
        var subscription = new SubscriptionId(event.subscription());
        var session = event.session().toString();
        Uni<?> applied = switch (event.type()) {
            case "SubscriptionCharged" -> service.chargeFor(customer, subscription, session);
            case "SubscriptionCredited" -> service.refundFor(customer, subscription, session);
            default -> Uni.createFrom().voidItem();
        };
        return applied
                .onFailure(f -> !permanent(f)).retry().withBackOff(Duration.ofMillis(200), Duration.ofSeconds(2)).atMost(3)
                .onFailure().invoke(f -> LOG.warnf("booking event %s %s (session %s, subscription %s) not applied: %s",
                        event.type(), event.id(), session, subscription.id(), f.getMessage()))
                .replaceWithVoid();
    }

    private static boolean permanent(Throwable f) {
        return f instanceof Problem.Exception p && PERMANENT.contains(p.code());
    }
}
