package ch.obya.pta.backoffice.payments;

import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;

import org.eclipse.microprofile.rest.client.annotation.RegisterClientHeaders;
import org.eclipse.microprofile.rest.client.inject.RegisterRestClient;

import io.smallrye.mutiny.Uni;

import ch.obya.pta.common.tenant.TenantHeadersFactory;

/** The business's own Stripe account, as pta-invoicing holds it. */
@RegisterRestClient(configKey = "invoicing")
@RegisterClientHeaders(TenantHeadersFactory.class)
@Path("/payments/account")
public interface InvoicingClient {

    /** @param mode CONNECTED (its account), OWN_ACCOUNT (the platform key's own) or NONE yet */
    record Status(String mode, String account, boolean chargesEnabled, boolean detailsSubmitted, boolean payoutsEnabled,
                  String currency) {
    }

    record Onboarding(String email, String country, String returnUrl, String refreshUrl) {
    }

    record Link(String url) {
    }

    @GET
    Uni<Status> status();

    @POST
    @Path("/onboarding")
    Uni<Link> onboarding(Onboarding onboarding);
}
