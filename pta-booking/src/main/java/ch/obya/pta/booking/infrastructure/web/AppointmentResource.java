package ch.obya.pta.booking.infrastructure.web;

import java.time.DayOfWeek;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import jakarta.inject.Inject;
import jakarta.ws.rs.BadRequestException;
import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.NotFoundException;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;

import org.eclipse.microprofile.openapi.annotations.enums.SchemaType;
import org.eclipse.microprofile.openapi.annotations.media.Content;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponseSchema;
import org.jboss.resteasy.reactive.ResponseStatus;
import org.jboss.resteasy.reactive.RestPath;
import org.jboss.resteasy.reactive.RestQuery;

import io.smallrye.mutiny.Uni;

import ch.obya.pta.booking.application.AppointmentService;
import ch.obya.pta.booking.domain.aggregate.Availability;
import ch.obya.pta.booking.domain.vo.ArticleId;
import ch.obya.pta.booking.domain.vo.DaysOff;
import ch.obya.pta.booking.domain.vo.Format;
import ch.obya.pta.booking.domain.vo.InstructorId;
import ch.obya.pta.booking.domain.vo.OpeningHours;
import ch.obya.pta.booking.domain.vo.ParticipantId;
import ch.obya.pta.booking.domain.vo.VenueId;

/**
 * Appointments in the coaches' free slots: their availability (back office), the free slots of a service, and the
 * booking of one.
 */
@Produces({"application/json", "application/problem+json"})
@Path("/")
public class AppointmentResource {

    public record HoursDto(DayOfWeek day, LocalTime from, LocalTime to, Set<Format> formats) {
    }

    public record DaysOffDto(LocalDate from, LocalDate to, String note) {
    }

    /**
     * @param bufferMinutes kept free between two sessions, except two remote ones
     * @param noticeMinutes how long before its start an appointment can still be booked
     * @param stepMinutes   the interval between two possible starts
     * @param homeAreas     postcodes (or their beginnings) of the home visits; empty: anywhere
     */
    public record AvailabilityDto(List<HoursDto> week, List<DaysOffDto> daysOff, int bufferMinutes, int noticeMinutes,
                                  int stepMinutes, Set<String> homeAreas) {
        static AvailabilityDto from(Availability a) {
            return new AvailabilityDto(
                    a.week().stream().map(h -> new HoursDto(h.day(), h.from(), h.to(), h.formats())).toList(),
                    a.daysOff().stream().map(d -> new DaysOffDto(d.from(), d.to(), d.note())).toList(),
                    (int) a.buffer().toMinutes(), (int) a.notice().toMinutes(), (int) a.step().toMinutes(), a.homeAreas());
        }

        Availability toDomain(InstructorId instructor) {
            return new Availability(instructor,
                    week == null ? List.of() : week.stream().map(h -> new OpeningHours(h.day(), h.from(), h.to(), h.formats())).toList(),
                    daysOff == null ? List.of() : daysOff.stream().map(d -> new DaysOff(d.from(), d.to(), d.note())).toList(),
                    Duration.ofMinutes(bufferMinutes), Duration.ofMinutes(noticeMinutes),
                    Duration.ofMinutes(stepMinutes == 0 ? 30 : stepMinutes), homeAreas);
        }
    }

    public record SlotDto(LocalDateTime start, LocalDateTime end, UUID instructor) {
    }

    /**
     * @param people   the client and their companions
     * @param address  for a home session: street and town
     * @param postcode for a home session
     * @param venue    for a gym session
     */
    public record NewAppointment(UUID article, Format format, LocalDateTime start, UUID participant, Integer people,
                                 String address, String postcode, UUID venue) {
    }

    /** @param payment pta-invoicing's order that paid for it */
    public record Confirmation(UUID participant, String payment) {
    }

    @Inject
    AppointmentService service;

    @GET
    @Path("instructors/{id}/availability")
    public Uni<AvailabilityDto> availability(@RestPath UUID id) {
        return service.availabilityOf(new InstructorId(id))
                .onItem().ifNull().failWith(() -> new NotFoundException("No availability for instructor " + id))
                .map(AvailabilityDto::from);
    }

    /** Defines when the instructor takes appointments (replaces the previous availability). */
    @PUT
    @Path("instructors/{id}/availability")
    @APIResponse(responseCode = "200", description = "OK",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = AvailabilityDto.class)))
    @APIResponse(responseCode = "400", description = "AvailabilityInvalid, e.g. hours ending before they start",
            content = @Content(mediaType = "application/problem+json", schema = @Schema(type = SchemaType.OBJECT)))
    public Uni<AvailabilityDto> define(@RestPath UUID id, AvailabilityDto input) {
        if (input == null) throw new BadRequestException("availability is required");
        return service.define(input.toDomain(new InstructorId(id))).map(AvailabilityDto::from);
    }

    /** The free slots of the service in the format, from {@code from} (default today) to {@code to} (default a week). */
    @GET
    @Path("appointments/slots")
    public Uni<List<SlotDto>> slots(@RestQuery UUID article, @RestQuery Format format, @RestQuery LocalDate from,
                                    @RestQuery LocalDate to, @RestQuery String postcode) {
        if (article == null || format == null) throw new BadRequestException("article and format are required");
        var start = from == null ? LocalDate.now() : from;
        var end = to == null ? start.plusDays(6) : to;
        if (end.isBefore(start)) throw new BadRequestException("'to' must not be before 'from'");
        return service.slots(new ArticleId(article), format, start, end, postcode)
                .map(list -> list.stream().map(s -> new SlotDto(s.start(), s.end(), s.instructor().id())).toList());
    }

    /** Keeps the slot for the participant while they pay for it online (see {@link AppointmentService#HOLD}). */
    @POST
    @Path("appointments/holds")
    @ResponseStatus(201)
    @APIResponseSchema(value = SessionDto.class, responseCode = "201", responseDescription = "Held")
    @APIResponse(responseCode = "409", description = "SlotNotFree: taken meanwhile",
            content = @Content(mediaType = "application/problem+json", schema = @Schema(type = SchemaType.OBJECT)))
    public Uni<SessionDto> hold(NewAppointment input) {
        var request = request(input);
        return service.hold(request).map(session -> SessionDto.from(session, request.participant()));
    }

    /** Books the held slot, paid: pta-invoicing calls it once the payment is received. Idempotent. */
    @POST
    @Path("appointments/{id}/confirm")
    @APIResponseSchema(value = SessionDto.class, responseCode = "200", responseDescription = "OK")
    @APIResponse(responseCode = "404", description = "The slot is not held any more",
            content = @Content(mediaType = "application/problem+json", schema = @Schema(type = SchemaType.OBJECT)))
    @APIResponse(responseCode = "409", description = "The slot was taken, or is held for another client; ConcurrentModification: to try again",
            content = @Content(mediaType = "application/problem+json", schema = @Schema(type = SchemaType.OBJECT)))
    public Uni<SessionDto> confirm(@RestPath UUID id, Confirmation input) {
        if (input == null || input.participant() == null || input.payment() == null || input.payment().isBlank()) {
            throw new BadRequestException("participant and payment are required");
        }
        var participant = new ParticipantId(input.participant());
        return service.confirm(new ch.obya.pta.booking.domain.vo.SessionId(id), participant, input.payment())
                .map(session -> SessionDto.from(session, participant));
    }

    /** Sets a held slot free: the participant gave up paying. */
    @DELETE
    @Path("appointments/{id}/hold")
    @ResponseStatus(204)
    public Uni<Void> release(@RestPath UUID id, @RestQuery UUID participant) {
        if (participant == null) throw new BadRequestException("participant is required");
        return service.release(new ch.obya.pta.booking.domain.vo.SessionId(id), new ParticipantId(participant));
    }

    private static AppointmentService.Request request(NewAppointment input) {
        if (input == null || input.article() == null || input.format() == null || input.start() == null || input.participant() == null) {
            throw new BadRequestException("article, format, start and participant are required");
        }
        return new AppointmentService.Request(new ArticleId(input.article()), input.format(), input.start(),
                new ParticipantId(input.participant()), input.people() == null ? 1 : input.people(), input.address(),
                input.postcode(), input.venue() == null ? null : new VenueId(input.venue()));
    }

    /** Books an appointment for the participant, using a credit of their subscription. */
    @POST
    @Path("appointments")
    @ResponseStatus(201)
    @APIResponseSchema(value = SessionDto.class, responseCode = "201", responseDescription = "Booked")
    @APIResponse(responseCode = "409", description = "SlotNotFree: taken meanwhile",
            content = @Content(mediaType = "application/problem+json", schema = @Schema(type = SchemaType.OBJECT)))
    @APIResponse(responseCode = "422", description = "NoActiveSubscription, or FreePassReserved: nothing they hold pays for it",
            content = @Content(mediaType = "application/problem+json", schema = @Schema(type = SchemaType.OBJECT)))
    public Uni<SessionDto> book(NewAppointment input) {
        if (input == null || input.article() == null || input.format() == null || input.start() == null || input.participant() == null) {
            throw new BadRequestException("article, format, start and participant are required");
        }
        var participant = new ParticipantId(input.participant());
        return service.book(new AppointmentService.Request(new ArticleId(input.article()), input.format(), input.start(),
                        participant, input.people() == null ? 1 : input.people(), input.address(), input.postcode(),
                        input.venue() == null ? null : new VenueId(input.venue())))
                .map(session -> SessionDto.from(session, participant));
    }
}
