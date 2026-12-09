package ch.obya.pta.invoicing.infrastructure.messaging;

import java.time.Duration;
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
import ch.obya.pta.invoicing.application.CheckoutService;

/**
 * pta-booking's events: a session paid online and cancelled in time (PaidBookingCancelled) is refunded, once,
 * however often the message comes. A failure of Stripe or of our own is retried at once, then the message is given
 * again later by JetStream (up to the consumer's max-deliver; then its advisory lands in the stream PTA_DEAD). An
 * unknown order or a payment that cannot be refunded is logged with the event's id and acknowledged: it stays in the
 * stream PTA_BOOKING, not given again. Each is applied in the business it names.
 */
@ApplicationScoped
public class BookingEventsConsumer {

    private static final Logger LOG = Logger.getLogger(BookingEventsConsumer.class);

    @Inject
    CheckoutService checkouts;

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
    Uni<Void> apply(JsonObject event) {
        if (!"PaidBookingCancelled".equals(event.getString("type")) || event.getString("payment") == null) {
            return Uni.createFrom().voidItem();
        }
        UUID order;
        try {
            order = UUID.fromString(event.getString("payment"));
        } catch (IllegalArgumentException notAnOrder) {
            LOG.warnf("PaidBookingCancelled %s: payment %s is not an order", event.getString("id"), event.getString("payment"));
            return Uni.createFrom().voidItem();
        }
        var tenant = TenantId.of(event.getString("tenant", legacy));
        return tenants.run(tenant, () -> checkouts.refund(order))
                .onFailure(f -> !permanent(f)).retry().withBackOff(Duration.ofMillis(500), Duration.ofSeconds(5)).atMost(3)
                .onFailure().invoke(f -> LOG.warnf("order %s (%s) not refunded: %s", order, tenant, f.getMessage()))
                .replaceWithVoid();
    }

    /** An unknown order or a payment that cannot be refunded: a retry cannot help. */
    private static boolean permanent(Throwable f) {
        return f instanceof Problem.Exception p && ("NoOrder".equals(p.code()) || "IllegalTransition".equals(p.code()));
    }
}
