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
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;

import org.eclipse.microprofile.rest.client.inject.RestClient;
import org.jboss.resteasy.reactive.RestQuery;

import io.smallrye.mutiny.Multi;
import io.smallrye.mutiny.Uni;

import ch.obya.pta.workspace.Problems;

/**
 * The coach's day in the request's business: the sessions they lead (classes and appointments) in their order, each
 * with who comes, booked or waiting, and how to reach them. Only the coach's own sessions and their participants.
 */
@Path("/agenda")
@Produces(MediaType.APPLICATION_JSON)
public class AgendaResource {

    /** @param instructor absent: the coach does not work for this business */
    public record Agenda(LocalDate day, Instructor instructor, List<AgendaSession> sessions) {
    }

    public record Instructor(UUID id, String name) {
    }

    /**
     * @param format  an appointment's (HOME, GYM, OUTDOOR, REMOTE...); absent for a class
     * @param meetingUrl a remote appointment's video room
     */
    public record AgendaSession(UUID id, String title, LocalTime start, LocalTime stop, String location,
                                Integer minSeats, Integer maxSeats, int bookedSeats, int waitlisted, boolean confirmed,
                                String format, Integer people, String meetingUrl, List<Participant> participants) {
    }

    /** @param status DONE, PREBOOKED or WAITING */
    public record Participant(UUID id, String name, String status, String email, String phone, String notes) {
    }

    @Inject
    Coach coach;

    @Inject
    @RestClient
    BookingClient booking;

    @Inject
    @RestClient
    CustomerClient customers;

    /** The coach's day ({@code day}, default today). */
    @GET
    public Uni<Agenda> day(@RestQuery LocalDate day) {
        var date = Optional.ofNullable(day).orElseGet(LocalDate::now);
        return coach.instructor().flatMap(found -> {
            if (found.isEmpty()) return Uni.createFrom().item(new Agenda(date, null, List.of()));
            var instructor = found.get();
            return booking.sessions(date, date, instructor.id(), true)
                    .onFailure().transform(f -> Problems.relay(f, "Your agenda is temporarily unavailable."))
                    .flatMap(sessions -> Multi.createFrom().iterable(sessions.stream()
                                    .sorted(Comparator.comparing(BookingClient.Session::start)).toList())
                            .onItem().transformToUniAndConcatenate(this::withParticipants)
                            .collect().asList())
                    .map(list -> new Agenda(date, new Instructor(instructor.id(), instructor.name()), list));
        });
    }

    private Uni<AgendaSession> withParticipants(BookingClient.Session s) {
        return booking.bookings(s.id())
                .onFailure().transform(f -> Problems.relay(f, "Your agenda is temporarily unavailable."))
                .flatMap(bookings -> Multi.createFrom().iterable(bookings)
                        .onItem().transformToUniAndConcatenate(this::participant)
                        .collect().asList())
                .map(participants -> new AgendaSession(s.id(), s.title(), s.start(), s.stop(), s.location(),
                        s.minSeats(), s.maxSeats(), s.bookedSeats(), s.waitlisted(), s.confirmed(), s.format(),
                        s.people(), s.meetingUrl(), participants.stream()
                        // booked first, then the waiting list
                        .sorted(Comparator.comparing((Participant p) -> "WAITING".equals(p.status())))
                        .toList()));
    }

    /** Who booked, as pta-customer knows them; a participant it cannot tell about keeps its booking. */
    private Uni<Participant> participant(BookingClient.Booking b) {
        var id = b.participant().id();
        return customers.customer(id)
                .map(c -> new Participant(id, name(c), b.status(),
                        c.email() == null ? null : c.email().address(),
                        c.phone() == null ? null : c.phone().number(), c.notes()))
                .onFailure().recoverWithItem(new Participant(id, null, b.status(), null, null, null));
    }

    private static String name(CustomerClient.Customer c) {
        return java.util.stream.Stream.of(c.firstName(), c.lastName())
                .filter(java.util.Objects::nonNull).map(CustomerClient.Content::content)
                .collect(Collectors.joining(" "));
    }
}
