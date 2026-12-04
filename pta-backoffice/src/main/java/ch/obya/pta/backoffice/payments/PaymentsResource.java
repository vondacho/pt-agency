package ch.obya.pta.backoffice.payments;

import jakarta.inject.Inject;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;

import org.eclipse.microprofile.jwt.JsonWebToken;
import org.eclipse.microprofile.rest.client.inject.RestClient;

import io.quarkus.security.identity.SecurityIdentity;
import io.smallrye.mutiny.Uni;

import ch.obya.pta.backoffice.Problems;
import ch.obya.pta.common.tenant.edge.CurrentBusiness;

/**
 * Online payments of the business: its own Stripe account (Stripe Connect), on which its customers pay it directly,
 * and the way to Stripe's onboarding to connect it.
 */
@Path("/payments")
@Produces(MediaType.APPLICATION_JSON)
public class PaymentsResource {

    static final String UNAVAILABLE = "Payments are temporarily unavailable.";

    /** @param country the business's country, ISO 3166 alpha-2 (e.g. CH, PT); Stripe's default when absent */
    public record Setup(String country) {
    }

    @Inject
    @RestClient
    InvoicingClient invoicing;

    @Inject
    CurrentBusiness current;

    @Inject
    SecurityIdentity identity;

    @GET
    public Uni<InvoicingClient.Status> status() {
        return invoicing.status().onFailure().transform(f -> Problems.relay(f, UNAVAILABLE));
    }

    /**
     * Where to send the user to set up (or go on setting up) the business's Stripe account: Stripe's onboarding, back
     * to the back office's payments page afterwards.
     */
    @POST
    @Path("/onboarding")
    @Consumes(MediaType.APPLICATION_JSON)
    public Uni<InvoicingClient.Link> onboarding(Setup setup) {
        var page = current.publicUrl() + "/payments";
        var email = identity.getPrincipal() instanceof JsonWebToken token && token.getClaim("email") != null
                ? token.getClaim("email").toString() : null;
        return invoicing.onboarding(new InvoicingClient.Onboarding(email, setup == null ? null : setup.country(),
                        page + "?from=stripe", page + "?expired=1"))
                .onFailure().transform(f -> Problems.relay(f, UNAVAILABLE));
    }
}
