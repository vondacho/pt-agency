package ch.obya.pta.invoicing.infrastructure.external;

import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.WebApplicationException;

import org.eclipse.microprofile.rest.client.inject.RegisterRestClient;
import org.eclipse.microprofile.rest.client.inject.RestClient;
import org.jboss.resteasy.reactive.RestPath;

import io.smallrye.mutiny.Uni;

import ch.obya.pta.invoicing.application.CustomerAccounts.Activation;
import ch.obya.pta.invoicing.application.Gifts;
import ch.obya.pta.invoicing.domain.InvoicingProblem;

/** The gifts, as held and sent by pta-customer. */
@ApplicationScoped
public class CustomerGiftsAdapter implements Gifts {

    public record GiftView(UUID id, Giver giver, Item item, String state, String payment) {
    }

    /** @param kind OWNER, STAFF, COACH or CUSTOMER */
    public record Giver(String kind, String id) {
    }

    public record Item(UUID article) {
    }

    @Path("/gifts/{id}")
    @org.eclipse.microprofile.rest.client.annotation.RegisterClientHeaders(ch.obya.pta.common.tenant.TenantHeadersFactory.class)
    @RegisterRestClient(configKey = "customer")
    public interface GiftClient {
        @GET
        Uni<GiftView> gift(@RestPath UUID id);

        @PUT
        @Path("/payment/{payment}")
        Uni<Void> paid(@RestPath UUID id, @RestPath String payment);

        @DELETE
        Uni<Void> cancel(@RestPath UUID id);
    }

    @RestClient
    GiftClient client;

    @Override
    public Uni<Gift> gift(UUID id) {
        return client.gift(id)
                .map(g -> new Gift(g.id(), g.item().article(), g.giver().id(), "CUSTOMER".equals(g.giver().kind()),
                        "OWNER".equals(g.giver().kind()), "UNPAID".equals(g.state()), g.payment()))
                .onFailure().transform(f -> status(f) == 404 ? InvoicingProblem.UnknownGift.toException(id).get() : unavailable(f));
    }

    @Override
    public Uni<Activation> paid(UUID id, UUID order) {
        return client.paid(id, order.toString())
                .<Activation>replaceWith(new Activation.Done())
                .onFailure().recoverWithItem(f -> {
                    // 404 (never paid for so long that it was removed) or 409 (cancelled, or paid with another order)
                    var status = status(f);
                    return new Activation.Failed("pta-customer " + (status == 0 ? f.getMessage() : status), status != 404 && status != 409);
                });
    }

    @Override
    public Uni<Void> cancel(UUID id) {
        return client.cancel(id)
                .onFailure().transform(f -> status(f) == 409 ? InvoicingProblem.GiftNotRefundable.toException().get()
                        : status(f) == 404 ? InvoicingProblem.UnknownGift.toException(id).get() : unavailable(f));
    }

    private static int status(Throwable f) {
        return f instanceof WebApplicationException wae ? wae.getResponse().getStatus() : 0;
    }

    private static Throwable unavailable(Throwable f) {
        return InvoicingProblem.ServiceUnavailable.toException("pta-customer", f.getMessage()).get();
    }
}
