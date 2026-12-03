package ch.obya.pta.backoffice.sessions;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;

import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;

import org.eclipse.microprofile.rest.client.inject.RegisterRestClient;
import org.jboss.resteasy.reactive.RestPath;
import org.jboss.resteasy.reactive.RestQuery;

import io.smallrye.mutiny.Uni;

/** Sessions, their bookings, instructors and venues, as held by pta-booking. */
@RegisterRestClient(configKey = "booking")
@org.eclipse.microprofile.rest.client.annotation.RegisterClientHeaders(ch.obya.pta.common.tenant.TenantHeadersFactory.class)
@Path("/")
public interface BookingClient {

    /** pta-booking's view of a session. */
    record Session(UUID id, String title, LocalDate day, LocalTime start, LocalTime stop, String location,
                   Integer minSeats, Integer maxSeats, int bookedSeats, Integer availableSeats, int waitlisted,
                   boolean confirmed, String instructor) {
    }

    record SessionDetails(Session session, UUID articleId, Instructor instructor, Venue venue, String note,
                          Integer cancellationHours) {
    }

    record Instructor(UUID id, String name, String bio) {
    }

    record Venue(UUID id, String name, String address, String accessNotes, String mapUrl) {
    }

    /** @param bookedAt when the participant booked: the waiting list is served in that order */
    record Booking(Ref session, Ref participant, String status, java.time.Instant bookedAt) {
    }

    record Ref(UUID id) {
    }

    /** A session to schedule, or the new values of one ({@code articleId} only read on creation). */
    record SessionInput(UUID articleId, String title, LocalDate day, LocalTime start, LocalTime stop, String location,
                        Integer minSeats, Integer maxSeats, UUID instructorId, UUID venueId, String note) {
    }

    @GET
    @Path("/sessions")
    Uni<List<Session>> sessions(@RestQuery LocalDate from, @RestQuery LocalDate to);

    @GET
    @Path("/sessions/{id}/details")
    Uni<SessionDetails> details(@RestPath UUID id);

    @GET
    @Path("/sessions/{id}/bookings")
    Uni<List<Booking>> bookings(@RestPath UUID id);

    @POST
    @Path("/sessions")
    Uni<Session> create(SessionInput input);

    @PUT
    @Path("/sessions/{id}")
    Uni<Session> update(@RestPath UUID id, SessionInput input);

    @DELETE
    @Path("/sessions/{id}")
    Uni<Void> remove(@RestPath UUID id);

    @GET
    @Path("/instructors")
    Uni<List<Instructor>> instructors();

    @GET
    @Path("/venues")
    Uni<List<Venue>> venues();
}
