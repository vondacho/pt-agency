package ch.obya.pta.booking.infrastructure.web;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import jakarta.inject.Inject;
import jakarta.ws.rs.*;

import ch.obya.pta.booking.domain.entity.Booking;

import org.jboss.resteasy.reactive.ResponseStatus;
import org.jboss.resteasy.reactive.RestQuery;
import org.zalando.problem.Problem;
import org.zalando.problem.Status;

import io.quarkus.resteasy.reactive.links.InjectRestLinks;
import io.quarkus.resteasy.reactive.links.RestLink;
import io.quarkus.resteasy.reactive.links.RestLinkType;
import io.smallrye.mutiny.Uni;

import ch.obya.pta.booking.application.ArticleStore;
import ch.obya.pta.booking.application.BookingService;
import ch.obya.pta.booking.domain.aggregate.Session;
import ch.obya.pta.booking.domain.repository.InstructorRepository;
import ch.obya.pta.booking.domain.repository.VenueRepository;
import ch.obya.pta.booking.domain.vo.Instructor;
import ch.obya.pta.booking.domain.vo.InstructorId;
import ch.obya.pta.booking.domain.vo.Venue;
import ch.obya.pta.booking.domain.repository.SessionRepository;
import ch.obya.pta.booking.domain.vo.ParticipantId;
import ch.obya.pta.booking.domain.vo.SessionId;

import ch.obya.pta.common.util.search.AttributeFilter;

import static ch.obya.pta.common.util.search.AttributeFilter.greaterThanOrEqual;
import static ch.obya.pta.common.util.search.AttributeFilter.lessThanOrEqual;

@Produces({"application/json", "application/problem+json"})
@Path("/sessions")
public class SessionResource {

    @Inject
    BookingService bookingService;
    @Inject
    SessionRepository sessionRepository;
    @Inject
    InstructorRepository instructors;
    @Inject
    VenueRepository venues;
    @Inject
    ArticleStore articleStore;

    static final int DEFAULT_PERIOD_DAYS = 7;

    /**
     * Lists the sessions taking place between {@code from} and {@code to} (inclusive), in chronological order.
     * Defaults to the coming {@value DEFAULT_PERIOD_DAYS} days starting today.
     * With {@code participant}, each session tells the status of that participant's booking, if any.
     * Appointments are private: listed only for the participant who booked them, or all with {@code appointments=true}
     * (back office, coach workspace). With {@code instructor}, only the sessions that instructor leads.
     */
    @GET
    public Uni<List<SessionDto>> list(@RestQuery LocalDate from, @RestQuery LocalDate to, @RestQuery UUID participant,
                                      @RestQuery boolean appointments, @RestQuery UUID instructor) {
        var start = Optional.ofNullable(from).orElseGet(LocalDate::now);
        var end = Optional.ofNullable(to).orElseGet(() -> start.plusDays(DEFAULT_PERIOD_DAYS));
        if (end.isBefore(start)) {
            return Uni.createFrom().failure(Problem.valueOf(Status.BAD_REQUEST, "'to' must not be before 'from'"));
        }
        var participantId = participant == null ? null : new ParticipantId(participant);
        return instructorNames().flatMap(names ->
                sessionRepository.findByCriteria(criteria(start, end, instructor))
                        .map(sessions -> sessions.stream()
                                .filter(session -> appointments || visible(session, participantId))
                                .map(session -> SessionDto.from(session, participantId, nameOf(session, names)))
                                .toList()));
    }

    private static Map<String, List<AttributeFilter>> criteria(LocalDate start, LocalDate end, UUID instructor) {
        var criteria = new java.util.HashMap<String, List<AttributeFilter>>();
        criteria.put("day", List.of(greaterThanOrEqual(start), lessThanOrEqual(end)));
        if (instructor != null) criteria.put("instructorId", List.of(AttributeFilter.equal(instructor)));
        return criteria;
    }

    /**
     * The session with its instructor, venue, note and cancellation deadline, for its overview.
     * With {@code participant}, the session tells the status of that participant's booking.
     * The deadline is left out when pta-shopping cannot answer: the rest of the overview stays available.
     */
    @GET
    @Path("{id}/details")
    public Uni<SessionDetailsDto> details(SessionId id, @RestQuery UUID participant, @RestQuery boolean appointments) {
        var participantId = participant == null ? null : new ParticipantId(participant);
        return bookingService.findOne(id)
                // someone else's appointment does not exist for this participant
                .invoke(session -> {
                    if (!appointments && !visible(session, participantId))
                        throw (RuntimeException) ch.obya.pta.common.domain.util.CommonProblem.EntityNotFound.toException("Session", id.id()).get();
                })
                .flatMap(session -> {
            var state = session.state();
            Uni<Instructor> instructor = state.instructor() == null ? Uni.createFrom().nullItem() : instructors.findOne(state.instructor());
            Uni<Venue> venue = state.venue() == null ? Uni.createFrom().nullItem() : venues.findOne(state.venue());
            Uni<Integer> deadline = articleStore.cancellationHoursOf(session.articleId()).onFailure().recoverWithNull();
            return instructor.flatMap(i -> venue.flatMap(v -> deadline.map(hours -> new SessionDetailsDto(
                    SessionDto.from(session, participantId, i == null ? null : i.name()),
                    session.articleId().id(),
                    SessionDetailsDto.InstructorDto.from(i),
                    SessionDetailsDto.VenueDto.from(v),
                    state.note(),
                    hours,
                    session.cancellableUntil(hours).orElse(null)))));
        });
    }

    /** A scheduled session is public; an appointment only for the participant who booked it. */
    private static boolean visible(Session session, ParticipantId participant) {
        return !session.isAppointment() || (participant != null && session.findBooking(participant).isPresent());
    }

    private Uni<Map<InstructorId, String>> instructorNames() {
        return instructors.findAll()
                .map(list -> list.stream().collect(java.util.stream.Collectors.toMap(Instructor::id, Instructor::name)));
    }

    private static String nameOf(Session session, Map<InstructorId, String> names) {
        return session.state().instructor() == null ? null : names.get(session.state().instructor());
    }

    @InjectRestLinks(RestLinkType.INSTANCE)
    @RestLink(rel = "self")
    @GET
    @Path("{id}")
    public Uni<SessionDto> get(SessionId id) {
        return bookingService.findOne(id).map(SessionDto::from);
    }

    /**
     * A session to schedule or the new values of a session; {@code articleId} is only read on creation.
     * Without {@code minSeats} and {@code maxSeats} the session is unlimited.
     */
    public record SessionInput(UUID articleId, String title, LocalDate day, java.time.LocalTime start, java.time.LocalTime stop,
                               String location, Integer minSeats, Integer maxSeats, UUID instructorId, UUID venueId, String note) {

        Session.TimeSlot slot() {
            if (day == null || start == null || stop == null) {
                throw Problem.valueOf(Status.BAD_REQUEST, "day, start and stop are required");
            }
            return new Session.TimeSlot(day, start, stop, java.time.Duration.between(start, stop));
        }

        ch.obya.pta.common.domain.vo.Quota quota() {
            return minSeats == null && maxSeats == null ? ch.obya.pta.common.domain.vo.Quota.unlimited()
                    : ch.obya.pta.common.domain.vo.Quota.of(minSeats == null ? 0 : minSeats, maxSeats);
        }

        ch.obya.pta.booking.domain.vo.Location place() {
            return location == null || location.isBlank() ? null : new ch.obya.pta.booking.domain.vo.Location(location);
        }

        InstructorId instructor() {
            return instructorId == null ? null : new InstructorId(instructorId);
        }

        ch.obya.pta.booking.domain.vo.VenueId venue() {
            return venueId == null ? null : new ch.obya.pta.booking.domain.vo.VenueId(venueId);
        }
    }

    /** Schedules a session. */
    @ResponseStatus(201)
    @POST
    @Consumes("application/json")
    public Uni<SessionDto> create(SessionInput input) {
        if (input == null || input.articleId() == null) {
            return Uni.createFrom().failure(Problem.valueOf(Status.BAD_REQUEST, "articleId is required"));
        }
        return Uni.createFrom().deferred(() -> bookingService.create(new ch.obya.pta.booking.domain.vo.ArticleId(input.articleId()),
                        input.title(), input.slot(), input.place(), input.quota(), input.instructor(), input.venue(), input.note()))
                .map(SessionDto::from);
    }

    /** Changes a session: every value of the input replaces the session's. */
    @PUT
    @Path("{id}")
    @Consumes("application/json")
    public Uni<SessionDto> update(SessionId id, SessionInput input) {
        if (input == null) {
            return Uni.createFrom().failure(Problem.valueOf(Status.BAD_REQUEST, "the session's values are required"));
        }
        return Uni.createFrom().deferred(() -> {
                    var slot = input.slot();
                    var quota = input.quota();
                    var place = input.place();
                    return bookingService.modify(id, m -> m.rename(input.title()).reschedule(slot).relocate(place).resize(quota)
                            .assign(input.instructor()).host(input.venue()).annotate(input.note()));
                })
                .map(SessionDto::from);
    }

    @DELETE
    @Path("{id}")
    public Uni<Void> remove(SessionId id) {
        return bookingService.remove(id);
    }

    @ResponseStatus(201)
    @POST
    @Path("{id}/bookings/{participant}")
    public Uni<BookingDto> book(SessionId id, ParticipantId participant) {
        return bookingService.book(id, participant).map(BookingDto::from);
    }

    @ResponseStatus(204)
    @DELETE
    @Path("{id}/bookings/{participant}")
    public Uni<Void> cancel(SessionId id, ParticipantId participant) {
        return bookingService.cancel(id, participant);
    }

    /** @param attendance ATTENDED, NO_SHOW, or null: not told */
    public record AttendanceInput(Booking.Attendance attendance) {
    }

    /**
     * Tells whether the participant came, once the session has started (422 before, or for someone on the waiting
     * list); null clears it.
     */
    @PUT
    @Path("{id}/bookings/{participant}/attendance")
    public Uni<BookingDto> attendance(SessionId id, ParticipantId participant, AttendanceInput input) {
        return bookingService.recordAttendance(id, participant, input == null ? null : input.attendance()).map(BookingDto::from);
    }

    @GET
    @Path("{id}/bookings")
    public Uni<List<BookingDto>> listBookings(SessionId id) {
        return bookingService.findOne(id)
                .map(s -> s.bookings().stream().map(BookingDto::from).toList());
    }
}
