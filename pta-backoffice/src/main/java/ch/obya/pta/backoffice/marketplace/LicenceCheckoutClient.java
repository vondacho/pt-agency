package ch.obya.pta.backoffice.marketplace;

import java.util.Map;
import java.util.UUID;

import jakarta.ws.rs.GET;
import jakarta.ws.rs.HeaderParam;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;

import org.eclipse.microprofile.rest.client.inject.RegisterRestClient;
import org.jboss.resteasy.reactive.RestPath;
import org.jboss.resteasy.reactive.RestQuery;

import io.smallrye.mutiny.Uni;

import ch.obya.pta.common.tenant.TenantContext;

/** Buying another business's pack (pta-invoicing): each call is in the seller's business, whom the money goes to. */
@RegisterRestClient(configKey = "invoicing")
@Path("/")
public interface LicenceCheckoutClient {

    record NewLicenceCheckout(String buyer, UUID pack, String email, String successUrl, String cancelUrl, String language) {
    }

    @POST
    @Path("/checkouts/licences")
    Uni<Map<String, Object>> checkout(@HeaderParam(TenantContext.HEADER) String seller, NewLicenceCheckout checkout);

    @GET
    @Path("/orders/{id}")
    Uni<Map<String, Object>> order(@HeaderParam(TenantContext.HEADER) String seller, @RestPath UUID id, @RestQuery String buyer);
}
