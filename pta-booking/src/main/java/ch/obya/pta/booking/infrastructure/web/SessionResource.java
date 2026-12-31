package ch.obya.pta.booking.infrastructure.web;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import jakarta.inject.Inject;
import jakarta.ws.rs.*;

import ch.obya.pta.booking.domain.entity.Booking;

import org.eclipse.microprofile.openapi.annotations.enums.SchemaType;
import org.eclipse.microprofile.openapi.annotations.media.Content;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponseSchema;
import org.jboss.resteasy.reactive.ResponseStatus;
import org.jboss.resteasy.reactive.RestQuery;
import ch.obya.pta.common.infrastructure.web.HttpProblem;

import io.quarkus.resteasy.reactive.links.InjectRestLinks;
import io.quarkus.resteasy.reactive.links.RestLink;
import io.quarkus.resteasy.reactive.links.RestLinkType;
import io.smallrye.mutiny.Uni;

import ch.obya.pta.booking.application.ArticleStore;
import ch.obya.pta.booking.application.BookingService;
import ch.obya.pta.booking.application.ProposalService;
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
    @Inject
    ProposalService proposalService;

    static final int DEFAULT_PERIOD_DAYS = 7;

    /**
     * Lists the sessions taking place between {@code from} and {@code to} (inclusive), in chronological order.
     * Defaults to the coming {@value DEFAULT_PERIOD_DAYS} days starting today.
     * With {@code participant}, each session tells the status of that participant's booking, if any.
     * Appointments are private: listed only for the participant who booked them, or all with {@code appointments=true}
     * (back office, coach workspace), then with whose they are; a slot nobody paid for in time is not. With {@code instructor}, only the sessions that instructor leads.
     */
    @GET
    public Uni<List<SessionDto>> list(@RestQuery LocalDate from, @RestQuery LocalDate to, @RestQuery UUID participant,
                                      @RestQuery boolean appointments, @RestQuery UUID instructor) {
        var start = Optional.ofNullable(from).orElseGet(LocalDate::now);
        var end = Optional.ofNullable(to).orElseGet(() -> start.plusDays(DEFAULT_PERIOD_DAYS));
        if (end.isBefore(start)) {
            return Uni.createFrom().failure(HttpProblem.badRequest("'to' must not be before 'from'"));
        }
        var participantId = participant == null ? null : new ParticipantId(participant);
        return instructorNames().flatMap(names ->
                sessionRepository.findByCriteria(criteria(start, end, instructor))
                        .map(sessions -> sessions.stream()
                                .filter(session -> !session.isExpiredHold(java.time.Instant.now()))
                                .filter(session -> appointments || visible(session, participantId))
                                .map(session -> SessionDto.from(session, participantId, nameOf(session, names), appointments))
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
                    SessionDto.from(session, participantId, i == null ? null : i.name(), appointments),
                    session.articleId().id(),
                    SessionDetailsDto.InstructorDto.from(i),
                    SessionDetailsDto.VenueDto.from(v),
                    state.note(),
                    hours,
                    session.cancellableUntil(hours).orElse(null)))));
        });
    }

    static final int MAX_PROPOSAL_DAYS = 31;

    /** @param rating null: not rated for this class; @param sessions those the instructor leads in the week */
    public record CandidateDto(UUID id, String name, Integer rating, int sessions) {
    }

    /** The instructors free for the session, the best one first. */
    public record ProposalDto(UUID session, List<CandidateDto> candidates) {
    }

    /** For the back office only. For each session without an instructor between the days (default: the coming week; at most {@value MAX_PROPOSAL_DAYS} days). */
    @GET
    @Path("proposals")
    public Uni<List<ProposalDto>> proposals(@RestQuery LocalDate from, @RestQuery LocalDate to) {
        var start = from == null ? LocalDate.now() : from;
        var end = to == null ? start.plusDays(DEFAULT_PERIOD_DAYS) : to;
        if (end.isBefore(start) || end.isAfter(start.plusDays(MAX_PROPOSAL_DAYS))) {
            return Uni.createFrom().failure(HttpProblem.badRequest("'to' must be within %d days from 'from'".formatted(MAX_PROPOSAL_DAYS)));
        }
        return proposalService.between(start, end).map(all -> all.stream()
                .map(p -> new ProposalDto(p.session().id().id(), p.candidates().stream()
                        .map(c -> new CandidateDto(c.instructor().id().id(), c.instructor().name(), c.rating(), c.sessions())).toList()))
                .toList());
    }

    /** A scheduled session is public; an appointment only for the participant who booked it. */
    private static boolean visible(Session session, ParticipantId participant) {
        return !session.isAppointment() || (participant != null && session.findBooking(participant).isPresent());
    }

    private Uni<Map<InstructorId, String>> instructorNames() {
        return instructors.findEveryone()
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
     * {@code word}: a few words to the clients whose session moves, read on a change only.
     * Without {@code location}, it is the venue's name. Without {@code minSeats} and {@code maxSeats} the session is unlimited.
     */
    public record SessionInput(UUID articleId, String title, LocalDate day, java.time.LocalTime start, java.time.LocalTime stop,
                               String location, Integer minSeats, Integer maxSeats, UUID instructorId, UUID venueId, String note, String word) {

        SessionInput on(LocalDate day) {
            return new SessionInput(articleId, title, day, start, stop, location, minSeats, maxSeats, instructorId, venueId, note, word);
        }

        Session.TimeSlot slot() {
            if (day == null || start == null || stop == null) {
                throw HttpProblem.badRequest("day, start and stop are required");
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

    /** The input's values; without a location, the session is at its venue, by the venue's name. */
    private Uni<Session.Plan> plan(SessionInput input) {
        return Uni.createFrom().deferred(() -> {
            var slot = input.slot();
            var place = input.place();
            var venue = input.venue();
            Uni<ch.obya.pta.booking.domain.vo.Location> location = place != null || venue == null ? Uni.createFrom().item(place)
                    : venues.findOne(venue).onItem().ifNull().failWith(() -> HttpProblem.badRequest("the venue does not exist"))
                            .map(v -> new ch.obya.pta.booking.domain.vo.Location(v.name()));
            return location.map(l -> new Session.Plan(input.title(), slot, l, input.quota(), input.instructor(), venue, input.note()));
        });
    }

    /**
     * Schedules a session. With {@code refuseBusy}, here and below: 409 ({@code InstructorBusy}, with the
     * {@code clashes}) and nothing saved when the instructor already leads another session at that time.
     */
    @ResponseStatus(201)
    @POST
    @Consumes("application/json")
    public Uni<SessionDto> create(SessionInput input, @RestQuery boolean refuseBusy) {
        if (input == null || input.articleId() == null) {
            return Uni.createFrom().failure(HttpProblem.badRequest("articleId is required"));
        }
        return plan(input).flatMap(p -> bookingService.create(new ch.obya.pta.booking.domain.vo.ArticleId(input.articleId()), p, refuseBusy))
                .map(SessionDto::from);
    }

    /** A session to schedule on each of the days, its own {@code day} left out. */
    public record SeriesInput(SessionInput session, List<LocalDate> days) {
    }

    /** Schedules a series: the session on each of the days, all of them or none; in chronological order. */
    @ResponseStatus(201)
    @POST
    @Path("series")
    @Consumes("application/json")
    public Uni<List<SessionDto>> createSeries(SeriesInput input, @RestQuery boolean refuseBusy) {
        if (input == null || input.session() == null || input.session().articleId() == null || input.days() == null
                || input.days().isEmpty() || input.days().contains(null)) {
            return Uni.createFrom().failure(HttpProblem.badRequest("the session, its articleId and the days are required"));
        }
        return plan(input.session().on(input.days().getFirst()))
                .flatMap(p -> bookingService.createSeries(new ch.obya.pta.booking.domain.vo.ArticleId(input.session().articleId()), p, input.days(), refuseBusy))
                .map(sessions -> sessions.stream().map(SessionDto::from).toList());
    }

    /** The session and the later ones of its series, in chronological order; the session only when it has none. */
    @GET
    @Path("{id}/following")
    public Uni<List<SessionDto>> following(SessionId id) {
        return bookingService.following(id).map(sessions -> sessions.stream().map(SessionDto::from).toList());
    }

    /**
     * Changes a session: every value of the input replaces the session's. With {@code following}, what changes also
     * changes in the later sessions of its series, which keep the rest; all of them are changed, or none. Of an
     * appointment, only the day, the times, the instructor and the note change: the rest is what its client booked.
     */
    @PUT
    @Path("{id}")
    @Consumes("application/json")
    @APIResponseSchema(value = SessionDto.class, responseCode = "200", responseDescription = "Changed")
    @APIResponse(responseCode = "400", description = "WordInvalid: the word to the clients is too long, or holds a link",
            content = @Content(mediaType = "application/problem+json", schema = @Schema(type = SchemaType.OBJECT)))
    @APIResponse(responseCode = "409", description = "InstructorBusy; BeingPaid: its client is paying for it",
            content = @Content(mediaType = "application/problem+json", schema = @Schema(type = SchemaType.OBJECT)))
    public Uni<SessionDto> update(SessionId id, @RestQuery boolean following, @RestQuery boolean refuseBusy, SessionInput input) {
        if (input == null) {
            return Uni.createFrom().failure(HttpProblem.badRequest("the session's values are required"));
        }
        return plan(input).flatMap(p -> following ? bookingService.modifyFollowing(id, p, refuseBusy, input.word())
                        : bookingService.modify(id, m -> m.rename(p.title()).reschedule(p.slot()).relocate(p.location()).resize(p.quota())
                                .assign(p.instructor()).host(p.venue()).annotate(p.note()), refuseBusy, input.word()))
                .map(SessionDto::from);
    }

    /**
     * @param instructorId who leads the session; null: nobody yet
     * @param word         to the client whose appointment it is, in the e-mail telling them who leads it now; null: none
     */
    public record AssignmentInput(UUID instructorId, String word) {
    }

    /**
     * Gives the session its instructor; with {@code following}, also the later ones of its series which had the same
     * one, or none as well. The sessions changed, in chronological order. The client of an appointment is told by e-mail.
     */
    @PUT
    @Path("{id}/instructor")
    @Consumes("application/json")
    @APIResponse(responseCode = "200", description = "Given",
            content = @Content(mediaType = "application/json", schema = @Schema(type = SchemaType.ARRAY, implementation = SessionDto.class)))
    @APIResponse(responseCode = "400", description = "WordInvalid: the word to the client is too long, or holds a link; or no such instructor",
            content = @Content(mediaType = "application/problem+json", schema = @Schema(type = SchemaType.OBJECT)))
    @APIResponse(responseCode = "409", description = "InstructorBusy; BeingPaid: its client is paying for it",
            content = @Content(mediaType = "application/problem+json", schema = @Schema(type = SchemaType.OBJECT)))
    public Uni<List<SessionDto>> assign(SessionId id, @RestQuery boolean following, @RestQuery boolean refuseBusy, AssignmentInput input) {
        var instructor = input == null || input.instructorId() == null ? null : new InstructorId(input.instructorId());
        Uni<Instructor> known = instructor == null ? Uni.createFrom().nullItem()
                : instructors.findOne(instructor).map(i -> i == null || i.left() ? null : i).onItem().ifNull().failWith(() -> HttpProblem.badRequest("the instructor does not exist"));
        return known.flatMap(i -> bookingService.assign(id, instructor, following, refuseBusy, input == null ? null : input.word())
                .map(sessions -> sessions.stream().map(s -> SessionDto.from(s, null, i == null ? null : i.name())).toList()));
    }

    /** Removes the session with its bookings; with {@code following}, the later ones of its series too. */
    @DELETE
    @Path("{id}")
    public Uni<Void> remove(SessionId id, @RestQuery boolean following) {
        return following ? bookingService.removeFollowing(id) : bookingService.remove(id);
    }

    /** @param word to the clients, in the e-mail telling them: at most 300 characters, no links; null: none */
    public record CancellationInput(String word) {
    }

    /** As the removal above, with a word to the clients: in the body, addresses being logged. */
    @ResponseStatus(204)
    @POST
    @Path("{id}/cancellation")
    @Consumes("application/json")
    @APIResponse(responseCode = "204", description = "Cancelled: the clients are told by e-mail")
    @APIResponse(responseCode = "400", description = "WordInvalid: too long, or with a link",
            content = @Content(mediaType = "application/problem+json", schema = @Schema(type = SchemaType.OBJECT)))
    public Uni<Void> cancelSession(SessionId id, @RestQuery boolean following, CancellationInput input) {
        var word = input == null ? null : input.word();
        return following ? bookingService.removeFollowing(id, word) : bookingService.remove(id, word);
    }

    @ResponseStatus(201)
    @POST
    @Path("{id}/bookings/{participant}")
    @APIResponseSchema(value = BookingDto.class, responseCode = "201", responseDescription = "Booked, or on the waiting list")
    @APIResponse(responseCode = "422", description = "NoActiveSubscription, or FreePassReserved: nothing they hold pays for it",
            content = @Content(mediaType = "application/problem+json", schema = @Schema(type = SchemaType.OBJECT)))
    public Uni<BookingDto> book(SessionId id, ParticipantId participant) {
        return bookingService.book(id, participant).map(BookingDto::from);
    }

    @ResponseStatus(204)
    @DELETE
    @Path("{id}/bookings/{participant}")
    @APIResponse(responseCode = "204", description = "Given up")
    @APIResponse(responseCode = "422", description = "CancellationClosed: too late",
            content = @Content(mediaType = "application/problem+json", schema = @Schema(type = SchemaType.OBJECT)))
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
