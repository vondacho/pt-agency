package ch.obya.pta.invoicing.infrastructure.messaging;

import java.time.Duration;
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
import ch.obya.pta.invoicing.application.CheckoutService;

/**
 * pta-booking's events: a session paid online and cancelled in time (PaidBookingCancelled) is refunded, once,
 * however often the message comes. A failure of Stripe or of our own is retried; an unknown order or a payment that
 * cannot be refunded goes to the dead-letter queue. Each is applied in the business it names.
 */
@ApplicationScoped
public class BookingEventsConsumer {

    private static final Logger LOG = Logger.getLogger(BookingEventsConsumer.class);

    @Inject
    CheckoutService checkouts;

    @Inject
    Tenants tenants;

    /** The business of a message sent before messages named theirs. */
    @ConfigProperty(name = "pta.tenant.legacy")
    String legacy;

    @Incoming("booking-events")
    public Uni<Void> on(JsonObject event) {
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
                .onFailure(f -> !(f instanceof Problem.Exception p && ("NoOrder".equals(p.code()) || "IllegalTransition".equals(p.code()))))
                .retry().withBackOff(Duration.ofMillis(500), Duration.ofSeconds(5)).atMost(3)
                .onFailure().invoke(f -> LOG.warnf("order %s (%s) not refunded: %s", order, tenant, f.getMessage()))
                .replaceWithVoid();
    }
}
