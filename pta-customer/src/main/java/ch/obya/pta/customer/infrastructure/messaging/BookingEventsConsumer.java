package ch.obya.pta.customer.infrastructure.messaging;

import java.time.Duration;
import java.time.Instant;
import java.util.Set;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import org.eclipse.microprofile.reactive.messaging.Incoming;
import org.eclipse.microprofile.reactive.messaging.Message;
import org.eclipse.microprofile.reactive.messaging.Metadata;
import org.jboss.logging.Logger;

import io.quarkiverse.reactive.messaging.nats.jetstream.client.message.NotAcknowledgeMetadata;
import io.smallrye.mutiny.Uni;
import io.vertx.core.json.JsonObject;

import org.eclipse.microprofile.config.inject.ConfigProperty;

import ch.obya.pta.common.domain.util.Problem;
import ch.obya.pta.common.tenant.TenantId;
import ch.obya.pta.common.tenant.Tenants;
import ch.obya.pta.customer.application.CustomerService;
import ch.obya.pta.customer.application.RewardService;
import ch.obya.pta.customer.domain.vo.CustomerId;
import ch.obya.pta.customer.domain.vo.SubscriptionId;

/**
 * pta-booking's events about the sessions of a pass: a session booked with it costs a session (SubscriptionCharged),
 * a cancelled one gives it back (SubscriptionCredited), the pass lasting a little longer when the business cancelled.
 * Applied once per session, however often a message comes, and in the order things happened, not the messages'.
 * The first one of an invited friend may bring a reward to who invited them.
 * A failure of our own (database) is retried at once, then the message is given again later by JetStream (up to the
 * consumer's max-deliver; then its advisory lands in the stream PTA_DEAD). A message that can never be applied is
 * logged with its id and acknowledged: it stays in the stream PTA_BOOKING, not given again. Each is applied in the
 * business it names.
 */
@ApplicationScoped
public class BookingEventsConsumer {

    private static final Logger LOG = Logger.getLogger(BookingEventsConsumer.class);

    /** Problems a retry cannot solve: the message is set aside at once. */
    private static final Set<String> PERMANENT = Set.of("SubscriptionWithoutCredit", "EntityNotFound", "NoCustomer");

    /**
     * pta-booking's message (BookingEventMessage).
     *
     * @param tenant     the business it happened in
     * @param byBusiness for SubscriptionCredited: whether the business cancelled the session; null: the client their booking
     */
    public record BookingEvent(UUID id, String type, Instant occurredAt, UUID session, UUID participant, UUID subscription,
                               String tenant, Boolean byBusiness) {
    }

    @Inject
    CustomerService service;

    @Inject
    RewardService rewards;

    @Inject
    Tenants tenants;

    /** How long JetStream waits before giving a failed message again. */
    static final Duration REDELIVERY = Duration.ofSeconds(30);

    /** The business of a message sent before messages named theirs. */
    @ConfigProperty(name = "pta.tenant.legacy")
    String legacy;

    @Incoming("booking-events")
    public Uni<Void> on(Message<JsonObject> message) {
        return Uni.createFrom().deferred(() -> apply(message.getPayload())).onItemOrFailure().transformToUni((done, failure) -> {
            if (failure == null) return Uni.createFrom().completionStage(message.ack());
            if (permanent(failure)) {
                LOG.errorf("booking event %s set aside: %s", message.getPayload().getString("id"), failure.getMessage());
                return Uni.createFrom().completionStage(message.ack());
            }
            return Uni.createFrom().completionStage(message.nack(failure, Metadata.of(NotAcknowledgeMetadata.of(REDELIVERY))));
        });
    }

    /** Applies one message; fails if it could not be. */
    Uni<Void> apply(JsonObject json) {
        var event = json.mapTo(BookingEvent.class);
        if (event.participant() == null || event.subscription() == null || event.session() == null) {
            LOG.debugf("booking event %s %s: nothing to count", event.type(), event.id());
            return Uni.createFrom().voidItem();
        }
        var customer = new CustomerId(event.participant());
        var subscription = new SubscriptionId(event.subscription());
        var session = event.session().toString();
        var when = event.occurredAt() == null ? Instant.now() : event.occurredAt();
        var tenant = TenantId.of(event.tenant() == null ? legacy : event.tenant());
        Uni<?> applied = tenants.run(tenant, () -> switch (event.type()) {
            case "SubscriptionCharged" -> service.chargeFor(customer, subscription, session, when)
                    .flatMap(charged -> rewards.booked(customer, charged));
            case "SubscriptionCredited" -> service.refundFor(customer, subscription, session, when,
                    Boolean.TRUE.equals(event.byBusiness())).replaceWithVoid();
            default -> Uni.createFrom().voidItem();
        });
        return applied
                .onFailure(f -> !permanent(f)).retry().withBackOff(Duration.ofMillis(200), Duration.ofSeconds(2)).atMost(3)
                .onFailure().invoke(f -> LOG.warnf("booking event %s %s (%s, session %s, subscription %s) not applied: %s",
                        event.type(), event.id(), tenant, session, subscription.id(), f.getMessage()))
                .replaceWithVoid();
    }

    /** A problem a retry cannot solve, or a message we cannot read. */
    private static boolean permanent(Throwable f) {
        return f instanceof Problem.Exception p && PERMANENT.contains(p.code()) || f instanceof IllegalArgumentException;
    }
}
