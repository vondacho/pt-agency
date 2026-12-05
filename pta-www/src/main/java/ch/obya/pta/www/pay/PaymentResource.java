package ch.obya.pta.www.pay;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import jakarta.inject.Inject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.HeaderParam;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.MediaType;

import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.eclipse.microprofile.rest.client.inject.RestClient;
import org.jboss.resteasy.reactive.ResponseStatus;
import org.jboss.resteasy.reactive.RestPath;

import io.smallrye.mutiny.Uni;

import ch.obya.pta.www.Problems;
import ch.obya.pta.www.auth.Participant;

/**
 * Buying a subscription or a pass online, for the signed-in participant. Served under {@code /api/me/payments}.
 * The participant pays on Stripe's page; the return addresses are the shop's, built here.
 */
@Path("/me/payments")
@Produces(MediaType.APPLICATION_JSON)
public class PaymentResource {

    /**
     * @param startDate first day of the subscription (default today)
     * @param language  the participant's language, for Stripe's page (fr, en, de, es, pt)
     */
    public record NewPayment(UUID articleId, LocalDate startDate, String language) {
    }

    /** @param checkoutUrl where to pay (Stripe), while pending */
    public record Started(UUID id, String checkoutUrl) {
    }

    /**
     * A payment of the participant.
     *
     * @param amount in centimes
     * @param status      PENDING, PAID (subscription on its way), ACTIVATED, EXPIRED, FAILED or REFUNDED
     * @param appointment true for a session paid when booked (rather than a subscription or a pass)
     * @param program     true for a programme of exercises, the participant's own once paid
     */
    public record MyPayment(UUID id, UUID articleId, String name, long amount, String currency, LocalDate startDate,
                            String status, Instant createdAt, Instant paidAt, boolean appointment, boolean program) {
        static MyPayment from(InvoicingClient.Order o) {
            return new MyPayment(o.id(), o.article(), o.articleName(), o.amount(), o.currency(), o.startDate(), o.status(),
                    o.createdAt(), o.paidAt(), o.appointment() != null, o.program() != null);
        }
    }

    @RestClient
    InvoicingClient invoicing;

    @Inject
    Participant participant;

    /** Public address of pta-www, where Stripe sends the participant back. */
    @jakarta.inject.Inject
    ch.obya.pta.common.tenant.edge.CurrentBusiness current;

    /** Opens a checkout; the SPA then sends the participant to {@code checkoutUrl}. */
    @POST
    @ResponseStatus(201)
    public Uni<Started> pay(NewPayment payment, @HeaderParam(Participant.REQUEST_HEADER) String requestHeader) {
        var id = participant.requireLinked(requestHeader);
        if (payment == null || payment.articleId() == null) {
            throw Problems.problem(400, "Please choose a subscription.");
        }
        var base = current.publicUrl();
        return invoicing.checkout(new InvoicingClient.NewCheckout(id, payment.articleId(), payment.startDate(),
                        base + "/shop/payment?order={order}", base + "/shop?payment=cancelled", payment.language()))
                .map(o -> new Started(o.id(), o.checkoutUrl()))
                .onFailure().transform(f -> Problems.relay(f, status -> switch (status) {
                    case 409 -> detailOr(f, "You already hold this subscription for these dates: choose a later start.");
                    case 422 -> "This subscription cannot be bought online for that date.";
                    default -> null;
                }, "Online payment is temporarily unavailable. You can still request it."));
    }

    /** One of the participant's payments: its status, e.g. once back from Stripe. */
    @GET
    @Path("/{payment}")
    public Uni<MyPayment> payment(@RestPath UUID payment) {
        var id = participant.requireLinked();
        return invoicing.order(payment, id).map(MyPayment::from)
                .onFailure().transform(f -> Problems.relay(f, status -> status == 404 ? "This payment does not exist." : null,
                        "Payments are temporarily unavailable."));
    }

    /** The participant's payments, latest first. Those never paid are left out. */
    @GET
    public Uni<List<MyPayment>> payments() {
        var id = participant.requireLinked();
        return invoicing.orders(id)
                .map(orders -> orders.stream()
                        .filter(o -> !"EXPIRED".equals(o.status()) && !"FAILED".equals(o.status()) && !"PENDING".equals(o.status()))
                        .map(MyPayment::from)
                        .toList())
                .onFailure().transform(f -> Problems.relay(f, status -> null, "Payments are temporarily unavailable."));
    }

    /** pta-invoicing's own explanation, when it is meant for the participant. */
    private static String detailOr(Throwable failure, String fallback) {
        if (failure instanceof WebApplicationException wae) {
            try {
                var body = wae.getResponse().readEntity(java.util.Map.class);
                if (body != null && body.get("detail") instanceof String detail && !detail.isBlank()) {
                    return detail;
                }
            } catch (RuntimeException ignored) {
                // no readable body
            }
        }
        return fallback;
    }
}
