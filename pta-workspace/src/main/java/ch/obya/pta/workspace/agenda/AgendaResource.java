package ch.obya.pta.workspace.agenda;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import jakarta.inject.Inject;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;

import org.eclipse.microprofile.rest.client.inject.RestClient;
import org.jboss.resteasy.reactive.RestPath;
import org.jboss.resteasy.reactive.RestQuery;

import io.smallrye.mutiny.Multi;
import io.smallrye.mutiny.Uni;

import ch.obya.pta.workspace.Problems;

/**
 * The coach's day across the businesses they coach for: the sessions they lead (classes and appointments) in their
 * order, each with its business and who comes, booked or waiting, and how to reach them. Only the coach's own
 * sessions and their participants.
 */
@Path("/agenda")
@Produces(MediaType.APPLICATION_JSON)
public class AgendaResource {

    /**
     * @param instructor the coach in the request's business; absent: they do not work for it
     * @param businesses the businesses the coach leads sessions for, as which instructor
     */
    public record Agenda(LocalDate day, Instructor instructor, List<AgendaBusiness> businesses,
                         List<AgendaSession> sessions) {
    }

    public record AgendaBusiness(String id, String name, Instructor instructor) {
    }

    public record Instructor(UUID id, String name) {
    }

    /**
     * @param format  an appointment's (HOME, GYM, OUTDOOR, REMOTE...); absent for a class
     * @param meetingUrl a remote appointment's video room
     * @param started has started: the coach can tell who came
     */
    public record AgendaSession(UUID id, Coach.Business business, String title, LocalTime start, LocalTime stop, String location,
                                Integer minSeats, Integer maxSeats, int bookedSeats, int waitlisted, boolean confirmed,
                                String format, Integer people, String meetingUrl, boolean started,
                                List<Participant> participants) {
    }

    /**
     * @param status     DONE, PREBOOKED or WAITING
     * @param attendance ATTENDED or NO_SHOW once told
     */
    public record Participant(UUID id, String name, String status, String attendance, String email, String phone,
                              String notes) {
    }

    /** @param attendance ATTENDED, NO_SHOW, or null: not told (what is asked, and what is then recorded) */
    public record AttendanceInput(String attendance) {
    }

    /** names in alphabetical order, accents aside; an unknown participant last */
    private static final Comparator<String> ROLL_CALL = Comparator.nullsLast(
            (x, y) -> java.text.Collator.getInstance(java.util.Locale.FRENCH).compare(x, y));

    /** the name a seated participant is called by; the waiting list keeps its order */
    private static String rollCallName(Participant p) {
        return "WAITING".equals(p.status()) ? "" : p.name();
    }

    @Inject
    Coach coach;

    @Inject
    @RestClient
    BookingClient booking;

    @Inject
    @RestClient
    CustomerClient customers;

    /** One business's part of the day: as which instructor, and their sessions. */
    private record Part(AgendaBusiness business, List<AgendaSession> sessions) {
    }

    /** The coach's day ({@code day}, default today), across their businesses. */
    @GET
    public Uni<Agenda> day(@RestQuery LocalDate day) {
        var date = Optional.ofNullable(day).orElseGet(LocalDate::now);
        return coach.businesses().onItem().transformToMulti(list -> Multi.createFrom().iterable(list))
                .onItem().transformToUniAndConcatenate(business -> part(business, date))
                .collect().asList()
                .map(parts -> {
                    var businesses = parts.stream().map(Part::business).filter(b -> b.instructor() != null).toList();
                    var here = businesses.stream().filter(b -> b.id().equals(coach.here())).findFirst()
                            .map(AgendaBusiness::instructor).orElse(null);
                    var sessions = parts.stream().flatMap(p -> p.sessions().stream())
                            .sorted(Comparator.comparing(AgendaSession::start)).toList();
                    return new Agenda(date, here, businesses, sessions);
                });
    }

    private Uni<Part> part(String id, LocalDate date) {
        return coach.business(id).flatMap(business -> coach.instructorIn(id).flatMap(found -> {
            if (found.isEmpty()) return Uni.createFrom().item(new Part(new AgendaBusiness(id, business.name(), null), List.of()));
            var instructor = found.get();
            return booking.sessions(id, date, date, instructor.id(), true)
                    .onFailure().transform(f -> Problems.relay(f, "Your agenda is temporarily unavailable."))
                    .flatMap(sessions -> Multi.createFrom().iterable(sessions)
                            .onItem().transformToUniAndConcatenate(s -> withParticipants(business, s))
                            .collect().asList())
                    .map(list -> new Part(new AgendaBusiness(id, business.name(),
                            new Instructor(instructor.id(), instructor.name())), list));
        }));
    }

    private Uni<AgendaSession> withParticipants(Coach.Business business, BookingClient.Session s) {
        return booking.bookings(business.id(), s.id())
                .onFailure().transform(f -> Problems.relay(f, "Your agenda is temporarily unavailable."))
                .flatMap(bookings -> Multi.createFrom().iterable(bookings)
                        .onItem().transformToUniAndConcatenate(b -> participant(business.id(), b))
                        .collect().asList())
                .map(participants -> new AgendaSession(s.id(), business, s.title(), s.start(), s.stop(), s.location(),
                        s.minSeats(), s.maxSeats(), s.bookedSeats(), s.waitlisted(), s.confirmed(), s.format(),
                        s.people(), s.meetingUrl(), !java.time.LocalDateTime.now().isBefore(s.day().atTime(s.start())),
                        participants.stream()
                        // who had a seat by name (a roll call), then the waiting list in its order
                        .sorted(Comparator.comparing((Participant p) -> "WAITING".equals(p.status()))
                                .thenComparing(AgendaResource::rollCallName, ROLL_CALL))
                        .toList()));
    }

    /**
     * Tells whether a participant came to one of the coach's sessions, once it has started (422 before, or for the
     * waiting list); null clears it. The session is of {@code business} (default: the request's), one the coach
     * coaches for. Another coach's session is unknown here (404).
     */
    @PUT
    @Path("/sessions/{session}/participants/{participant}/attendance")
    @Consumes(MediaType.APPLICATION_JSON)
    public Uni<AttendanceInput> attendance(@RestPath UUID session, @RestPath UUID participant,
                                           @RestQuery String business, AttendanceInput input) {
        var attendance = input == null ? null : input.attendance();
        var of = business == null || business.isBlank() ? coach.here() : business;
        return coach.coaches(of).flatMap(coaches -> !coaches ? Uni.createFrom().<AttendanceInput>failure(Problems.problem(404, "Not one of your sessions."))
                : coach.instructorIn(of).flatMap(found -> found.isEmpty()
                ? Uni.createFrom().failure(Problems.problem(404, "Not one of your sessions."))
                : booking.details(of, session, true)
                        .onFailure().transform(f -> Problems.relay(f, "Your agenda is temporarily unavailable."))
                        .flatMap(details -> details.instructor() == null || !found.get().id().equals(details.instructor().id())
                                ? Uni.createFrom().<AttendanceInput>failure(Problems.problem(404, "Not one of your sessions."))
                                : booking.attendance(of, session, participant, new BookingClient.AttendanceInput(attendance))
                                        .onFailure().transform(f -> Problems.relay(f, "Your agenda is temporarily unavailable."))
                                        .map(b -> new AttendanceInput(b.attendance())))));
    }

    /** Who booked, as pta-customer knows them; a participant it cannot tell about keeps its booking. */
    private Uni<Participant> participant(String business, BookingClient.Booking b) {
        var id = b.participant().id();
        return customers.customer(business, id)
                .map(c -> new Participant(id, name(c), b.status(), b.attendance(),
                        c.email() == null ? null : c.email().address(),
                        c.phone() == null ? null : c.phone().number(), c.notes()))
                .onFailure().recoverWithItem(new Participant(id, null, b.status(), b.attendance(), null, null, null));
    }

    private static String name(CustomerClient.Customer c) {
        return java.util.stream.Stream.of(c.firstName(), c.lastName())
                .filter(java.util.Objects::nonNull).map(CustomerClient.Content::content)
                .collect(Collectors.joining(" "));
    }
}
