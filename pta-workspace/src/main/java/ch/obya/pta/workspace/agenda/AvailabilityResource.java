package ch.obya.pta.workspace.agenda;

import java.util.List;
import java.util.Set;

import jakarta.inject.Inject;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.MediaType;

import org.eclipse.microprofile.rest.client.inject.RestClient;

import io.smallrye.mutiny.Uni;

import ch.obya.pta.workspace.Problems;

/**
 * When the coach takes appointments in the request's business: their opening hours per day of the week (with the
 * formats taken then), days off, the time kept between two sessions, how long ahead a client must book, the interval
 * between two possible starts and where they make home visits. Only the coach's own.
 */
@Path("/availability")
@Produces(MediaType.APPLICATION_JSON)
public class AvailabilityResource {

    /** None defined yet: no opening hours, starts every 30 minutes. */
    static final BookingClient.Availability NONE = new BookingClient.Availability(List.of(), List.of(), 0, 0, 30, Set.of());

    @Inject
    Coach coach;

    @Inject
    @RestClient
    BookingClient booking;

    @GET
    public Uni<BookingClient.Availability> availability() {
        return instructor().flatMap(id -> booking.availability(id)
                .onFailure(AvailabilityResource::notFound).recoverWithItem(NONE)
                .onFailure().transform(f -> Problems.relay(f, "Your availability is temporarily unavailable.")));
    }

    /** Replaces the coach's availability; 422 with the reason when it is not valid. */
    @PUT
    @Consumes(MediaType.APPLICATION_JSON)
    public Uni<BookingClient.Availability> define(BookingClient.Availability availability) {
        if (availability == null) throw Problems.problem(400, "The availability is required.");
        return instructor().flatMap(id -> booking.define(id, availability)
                .onFailure().transform(f -> Problems.relay(f, "Your availability is temporarily unavailable.")));
    }

    private Uni<java.util.UUID> instructor() {
        return coach.instructor().map(found -> found
                .orElseThrow(() -> Problems.problem(404, "You do not coach for this business."))
                .id());
    }

    private static boolean notFound(Throwable f) {
        return f instanceof WebApplicationException e && e.getResponse().getStatus() == 404;
    }
}
