package ch.obya.pta.workspace.agenda;

import java.util.UUID;

import jakarta.ws.rs.GET;
import jakarta.ws.rs.HeaderParam;
import jakarta.ws.rs.Path;

import org.eclipse.microprofile.rest.client.annotation.RegisterClientHeaders;
import org.eclipse.microprofile.rest.client.inject.RegisterRestClient;
import org.jboss.resteasy.reactive.RestPath;

import io.smallrye.mutiny.Uni;

import ch.obya.pta.common.tenant.TenantContext;
import ch.obya.pta.common.tenant.TenantHeadersFactory;

/** The participants of the business, as held by pta-customer: what a coach needs to know of who they train. */
@RegisterRestClient(configKey = "customer")
@RegisterClientHeaders(TenantHeadersFactory.class)
@Path("/customers")
public interface CustomerClient {

    record Customer(Ref id, Content firstName, Content lastName, Birth birth, Email email, Phone phone, String notes) {
    }

    record Ref(UUID id) {
    }

    record Content(String content) {
    }

    record Birth(java.time.LocalDate date) {
    }

    record Email(String address) {
    }

    record Phone(String number) {
    }

    @GET
    @Path("/{id}")
    Uni<Customer> customer(@HeaderParam(TenantContext.HEADER) String business, @RestPath UUID id);
}
