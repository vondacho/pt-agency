package ch.obya.pta.www.appointment;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;

import org.eclipse.microprofile.rest.client.inject.RegisterRestClient;
import org.jboss.resteasy.reactive.RestQuery;

import io.smallrye.mutiny.Uni;

import ch.obya.pta.www.booking.SessionView;

/** Appointments in the coaches' free slots, and the gyms, as held by pta-booking. */
@RegisterRestClient(configKey = "booking")
@org.eclipse.microprofile.rest.client.annotation.RegisterClientHeaders(ch.obya.pta.common.tenant.TenantHeadersFactory.class)
@Path("/")
public interface AppointmentClient {

    record Slot(LocalDateTime start, LocalDateTime end, UUID instructor) {
    }

    record NewAppointment(UUID article, String format, LocalDateTime start, UUID participant, int people,
                          String address, String postcode, UUID venue) {
    }

    record Venue(UUID id, String name, String address) {
    }

    @GET
    @Path("appointments/slots")
    Uni<List<Slot>> slots(@RestQuery UUID article, @RestQuery String format, @RestQuery LocalDate from,
                          @RestQuery LocalDate to, @RestQuery String postcode);

    @POST
    @Path("appointments")
    Uni<SessionView> book(NewAppointment appointment);

    /** Keeps the slot for the participant while they pay for it. */
    @POST
    @Path("appointments/holds")
    Uni<SessionView> hold(NewAppointment appointment);

    @jakarta.ws.rs.DELETE
    @Path("appointments/{id}/hold")
    Uni<Void> release(@org.jboss.resteasy.reactive.RestPath UUID id, @RestQuery UUID participant);

    @GET
    @Path("venues")
    Uni<List<Venue>> venues();
}
