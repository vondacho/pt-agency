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

import org.eclipse.microprofile.config.inject.ConfigProperty;

import ch.obya.pta.common.domain.util.Problem;
import ch.obya.pta.common.tenant.TenantId;
import ch.obya.pta.common.tenant.Tenants;
import ch.obya.pta.customer.application.CustomerService;
import ch.obya.pta.customer.domain.vo.CustomerId;
import ch.obya.pta.customer.domain.vo.SubscriptionId;

/**
 * pta-booking's events about the sessions of a pass: a session booked with it costs a session (SubscriptionCharged),
 * a cancelled one gives it back (SubscriptionCredited). Applied once per session, however often a message comes.
 * A failure of our own (database) is retried; a message that can never be applied fails, and the broker sets it
 * aside (dead-letter queue) rather than giving it again. Each is applied in the business it names.
 */
@ApplicationScoped
public class BookingEventsConsumer {

    private static final Logger LOG = Logger.getLogger(BookingEventsConsumer.class);

    /** Problems a retry cannot solve: the message goes to the dead-letter queue at once. */
    private static final Set<String> PERMANENT = Set.of("SubscriptionWithoutCredit", "EntityNotFound", "NoCustomer");

    /** pta-booking's message (BookingEventMessage); {@code tenant} the business it happened in. */
    public record BookingEvent(UUID id, String type, Instant occurredAt, UUID session, UUID participant, UUID subscription,
                               String tenant) {
    }

    @Inject
    CustomerService service;

    @Inject
    Tenants tenants;

    /** The business of a message sent before messages named theirs. */
    @ConfigProperty(name = "pta.tenant.legacy")
    String legacy;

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
        var tenant = TenantId.of(event.tenant() == null ? legacy : event.tenant());
        Uni<?> applied = tenants.run(tenant, () -> switch (event.type()) {
            case "SubscriptionCharged" -> service.chargeFor(customer, subscription, session).replaceWithVoid();
            case "SubscriptionCredited" -> service.refundFor(customer, subscription, session).replaceWithVoid();
            default -> Uni.createFrom().voidItem();
        });
        return applied
                .onFailure(f -> !permanent(f)).retry().withBackOff(Duration.ofMillis(200), Duration.ofSeconds(2)).atMost(3)
                .onFailure().invoke(f -> LOG.warnf("booking event %s %s (%s, session %s, subscription %s) not applied: %s",
                        event.type(), event.id(), tenant, session, subscription.id(), f.getMessage()))
                .replaceWithVoid();
    }

    private static boolean permanent(Throwable f) {
        return f instanceof Problem.Exception p && PERMANENT.contains(p.code());
    }
}
