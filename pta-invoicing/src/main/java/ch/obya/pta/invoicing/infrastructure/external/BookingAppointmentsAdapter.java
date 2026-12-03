package ch.obya.pta.invoicing.infrastructure.external;

import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.WebApplicationException;

import org.eclipse.microprofile.rest.client.inject.RegisterRestClient;
import org.eclipse.microprofile.rest.client.inject.RestClient;
import org.jboss.logging.Logger;
import org.jboss.resteasy.reactive.RestPath;
import org.jboss.resteasy.reactive.RestQuery;

import io.smallrye.mutiny.Uni;

import ch.obya.pta.invoicing.application.Appointments;
import ch.obya.pta.invoicing.application.CustomerAccounts.Activation;

/** The slots held in pta-booking, confirmed once paid. */
@ApplicationScoped
public class BookingAppointmentsAdapter implements Appointments {

    private static final Logger LOG = Logger.getLogger(BookingAppointmentsAdapter.class);

    public record Confirmation(UUID participant, String payment) {
    }

    @Path("/appointments")
    @org.eclipse.microprofile.rest.client.annotation.RegisterClientHeaders(ch.obya.pta.common.tenant.TenantHeadersFactory.class)
    @RegisterRestClient(configKey = "booking")
    public interface BookingClient {
        @POST
        @Path("/{id}/confirm")
        Uni<jakarta.ws.rs.core.Response> confirm(@RestPath UUID id, Confirmation confirmation);

        @DELETE
        @Path("/{id}/hold")
        Uni<Void> release(@RestPath UUID id, @RestQuery UUID participant);
    }

    @RestClient
    BookingClient client;

    @Override
    public Uni<Activation> confirm(UUID session, UUID customer, UUID order) {
        return client.confirm(session, new Confirmation(customer, order.toString()))
                .<Activation>map(r -> new Activation.Done())
                .onFailure().recoverWithItem(f -> {
                    // 404 (no such hold) or 409 (slot taken, not held for this customer): it will never be booked
                    var status = f instanceof WebApplicationException wae ? wae.getResponse().getStatus() : 0;
                    var permanent = status == 404 || status == 409;
                    return new Activation.Failed("pta-booking " + (status == 0 ? f.getMessage() : status), !permanent);
                });
    }

    @Override
    public Uni<Void> release(UUID session, UUID customer) {
        return client.release(session, customer)
                .onFailure().invoke(f -> LOG.debugf("hold %s not released: %s", session, f.getMessage()))
                .onFailure().recoverWithNull();
    }
}
