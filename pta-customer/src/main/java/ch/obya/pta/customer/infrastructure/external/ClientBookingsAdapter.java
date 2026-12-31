package ch.obya.pta.customer.infrastructure.external;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;

import org.eclipse.microprofile.rest.client.annotation.RegisterClientHeaders;
import org.eclipse.microprofile.rest.client.annotation.RegisterProvider;
import org.eclipse.microprofile.rest.client.inject.RegisterRestClient;
import org.eclipse.microprofile.rest.client.inject.RestClient;
import org.jboss.resteasy.reactive.RestPath;

import io.smallrye.mutiny.Uni;

import ch.obya.pta.common.caller.CallerSignature;
import ch.obya.pta.common.tenant.TenantHeadersFactory;
import ch.obya.pta.customer.application.ClientBookings;
import ch.obya.pta.customer.domain.util.CustomerProblem;
import ch.obya.pta.customer.domain.vo.CustomerId;

/** A client's bookings, in pta-booking. */
@ApplicationScoped
public class ClientBookingsAdapter implements ClientBookings {

    @RestClient
    BookingClient client;

    @Override
    public Uni<List<Booking>> toCome(CustomerId id) {
        return client.wouldLose(id.id()).onFailure().transform(ClientBookingsAdapter::unavailable);
    }

    @Override
    public Uni<List<Booking>> cancel(CustomerId id, Instant before) {
        return client.close(id.id(), new Closing(before)).onFailure().transform(ClientBookingsAdapter::unavailable);
    }

    @Override
    public Uni<Void> forget(CustomerId id) {
        return client.forget(id.id()).onFailure().transform(ClientBookingsAdapter::unavailable);
    }

    private static Throwable unavailable(Throwable f) {
        return CustomerProblem.ServiceUnavailable.toException("pta-booking", f.getMessage()).get();
    }

    public record Closing(Instant before) {
    }

    @Path("/participants/{id}")
    @RegisterClientHeaders(TenantHeadersFactory.class)
    @RegisterRestClient(configKey = "booking")
    @RegisterProvider(CallerSignature.class)
    public interface BookingClient {
        @GET
        @Path("/closure")
        Uni<List<Booking>> wouldLose(@RestPath UUID id);

        @POST
        @Path("/closure")
        Uni<List<Booking>> close(@RestPath UUID id, Closing closing);

        @POST
        @Path("/erasure")
        Uni<Void> forget(@RestPath UUID id);
    }
}
