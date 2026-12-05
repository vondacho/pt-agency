package ch.obya.pta.workspace.agenda;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;

import jakarta.ws.rs.GET;
import jakarta.ws.rs.HeaderParam;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;

import org.eclipse.microprofile.rest.client.annotation.RegisterClientHeaders;
import org.eclipse.microprofile.rest.client.inject.RegisterRestClient;
import org.jboss.resteasy.reactive.RestPath;
import org.jboss.resteasy.reactive.RestQuery;

import io.smallrye.mutiny.Uni;

import ch.obya.pta.common.tenant.TenantContext;
import ch.obya.pta.common.tenant.TenantHeadersFactory;

/** A coach's sessions and who booked them, as held by pta-booking (in the request's business). */
@RegisterRestClient(configKey = "booking")
@RegisterClientHeaders(TenantHeadersFactory.class)
@Path("/")
/*
 * The calls about a coach's sessions name their business ({@code business}, a slug): a coach's agenda spans every
 * business they coach for. The availability is the request's business's.
 */
public interface BookingClient {

    /** pta-booking's view of a session; an appointment has a format, its number of people and its video room. */
    record Session(UUID id, String title, LocalDate day, LocalTime start, LocalTime stop, String location,
                   Integer minSeats, Integer maxSeats, int bookedSeats, Integer availableSeats, int waitlisted,
                   boolean confirmed, String instructor, String format, Integer people, String meetingUrl,
                   Instant heldUntil) {
    }

    record Instructor(UUID id, String name, String bio) {
    }

    /**
     * @param status     DONE, PREBOOKED (paid with a pass, unconfirmed) or WAITING
     * @param attendance ATTENDED or NO_SHOW once the coach told
     */
    record Booking(Ref session, Ref participant, String status, Instant bookedAt, String attendance) {
    }

    /** A session with who leads it. */
    record SessionDetails(Session session, Instructor instructor) {
    }

    /** @param attendance ATTENDED, NO_SHOW or null */
    record AttendanceInput(String attendance) {
    }

    /**
     * When an instructor takes appointments, as pta-booking holds it.
     *
     * @param homeAreas postcodes (or their beginnings) of the home visits; empty: anywhere
     */
    record Availability(List<Hours> week, List<DaysOff> daysOff, int bufferMinutes, int noticeMinutes, int stepMinutes,
                        java.util.Set<String> homeAreas) {
    }

    /** @param formats HOME, REMOTE, GYM taken then; empty: all */
    record Hours(java.time.DayOfWeek day, LocalTime from, LocalTime to, java.util.Set<String> formats) {
    }

    record DaysOff(LocalDate from, LocalDate to, String note) {
    }

    record Ref(UUID id) {
    }

    /** The sessions an instructor leads, appointments included. */
    @GET
    @Path("/sessions")
    Uni<List<Session>> sessions(@HeaderParam(TenantContext.HEADER) String business, @RestQuery LocalDate from, @RestQuery LocalDate to, @RestQuery UUID instructor,
                                @RestQuery boolean appointments);

    @GET
    @Path("/sessions/{id}/bookings")
    Uni<List<Booking>> bookings(@HeaderParam(TenantContext.HEADER) String business, @RestPath UUID id);

    /** The session with its instructor, appointments included. */
    @GET
    @Path("/sessions/{id}/details")
    Uni<SessionDetails> details(@HeaderParam(TenantContext.HEADER) String business, @RestPath UUID id, @RestQuery boolean appointments);

    /** Tells whether the participant came, once the session has started. */
    @PUT
    @Path("/sessions/{id}/bookings/{participant}/attendance")
    Uni<Booking> attendance(@HeaderParam(TenantContext.HEADER) String business, @RestPath UUID id, @RestPath UUID participant, AttendanceInput input);

    /** 404 when the instructor has defined none. */
    @GET
    @Path("/instructors/{id}/availability")
    Uni<Availability> availability(@RestPath UUID id);

    /** Replaces the instructor's availability; 422 when it is not valid. */
    @PUT
    @Path("/instructors/{id}/availability")
    Uni<Availability> define(@RestPath UUID id, Availability availability);

    /** @param business where the coach coaches, as which instructor (id, name) */
    record Engagement(String business, UUID id, String name) {
    }

    /** Where the platform account is an instructor, across businesses (the platform's query: no business). */
    @GET
    @Path("/platform/instructors")
    Uni<List<Engagement>> engagements(@RestQuery String account);

    /** The instructor a coach's platform account is in this business: none or one. */
    @GET
    @Path("/instructors")
    Uni<List<Instructor>> instructors(@HeaderParam(TenantContext.HEADER) String business, @RestQuery String account);
}
